package cn.iocoder.yudao.module.ai1.service.feishu;

import cn.hutool.core.util.StrUtil;
import cn.hutool.http.HttpRequest;
import cn.hutool.json.JSONUtil;
import cn.iocoder.yudao.module.ai1.dal.dataobject.feishu.AiFeishuConfigDO;
import cn.iocoder.yudao.module.ai1.dal.mysql.feishu.AiFeishuConfigMapper;
import cn.iocoder.yudao.module.ai1.framework.feishu.FeishuProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.ai1.enums.ErrorCodeConstants.FEISHU_MESSAGE_SEND_FAIL;

/** Sends direct messages through a Feishu self-built app bot. */
@Service
@Slf4j
public class FeishuMessageService {

    private static final String TOKEN_URL = "https://open.feishu.cn/open-apis/auth/v3/tenant_access_token/internal";
    private static final String MESSAGE_URL = "https://open.feishu.cn/open-apis/im/v1/messages";

    @Resource
    private FeishuProperties properties;
    @Resource private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;
    @Resource
    private AiFeishuConfigMapper feishuConfigMapper;

    @Resource @org.springframework.context.annotation.Lazy private FeishuChatRuntime chatRuntime;

    private volatile String tenantAccessToken;
    private volatile String tokenAppId;
    private volatile Instant tokenExpiresAt = Instant.EPOCH;

    public void sendTextToDefaultUser(String text) {
        AiFeishuConfigDO config = getCurrentConfig();
        sendText(config.getReceiverOpenId(), text);
    }

    /** Optional legacy notification. Feishu chat sessions already reply in their source conversation. */
    public void sendSessionReplyToDefaultUser(Long sessionId, String text) {
        AiFeishuConfigDO config = getCurrentConfig();
        if (!Boolean.TRUE.equals(config.getAutoPushEnabled())) return;
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM ai1_feishu_chat_session WHERE tenant_id=? AND session_id=?",
                Long.class, cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder.getRequiredTenantId(), sessionId);
        if (count != null && count > 0) return;
        sendText(config.getReceiverOpenId(), text);
    }

    public AiFeishuConfigDO getCurrentConfig() {
        AiFeishuConfigDO config = feishuConfigMapper.selectCurrent();
        if (config != null) {
            return config;
        }
        config = new AiFeishuConfigDO();
        config.setAppId(properties.getAppId());
        config.setAppSecret(properties.getAppSecret());
        config.setReceiverOpenId(properties.getReceiverOpenId());
        return config;
    }

    public boolean hasConfiguredSecret() {
        AiFeishuConfigDO config = getCurrentConfig();
        return StrUtil.isNotBlank(config.getAppSecret());
    }

    public void saveConfig(String appId, String appSecret, String receiverOpenId, Boolean autoPushEnabled) {
        AiFeishuConfigDO config = feishuConfigMapper.selectCurrent();
        if (config == null) {
            config = new AiFeishuConfigDO();
        }
        String previousAppId = config.getId() == null ? properties.getAppId() : config.getAppId();
        if (!java.util.Objects.equals(previousAppId, appId) && StrUtil.isBlank(appSecret)) {
            throw new IllegalArgumentException("修改 App ID 时请重新填写 App Secret");
        }
        config.setAppId(appId);
        config.setReceiverOpenId(receiverOpenId);
        if (autoPushEnabled != null) config.setAutoPushEnabled(autoPushEnabled);
        if (StrUtil.isNotBlank(appSecret)) {
            config.setAppSecret(appSecret);
        } else if (StrUtil.isBlank(config.getAppSecret())) {
            config.setAppSecret(properties.getAppSecret());
        }
        if (config.getId() == null) {
            feishuConfigMapper.insert(config);
        } else {
            feishuConfigMapper.updateById(config);
        }
        synchronized (this) {
            tenantAccessToken = null;
            tokenAppId = null;
            tokenExpiresAt = Instant.EPOCH;
        }
        chatRuntime.refresh();
    }

    public void sendText(String openId, String text) {
        AiFeishuConfigDO config = getCurrentConfig();
        sendText(config.getAppId(), config.getAppSecret(), openId, text);
    }

    private void sendText(String appId, String appSecret, String openId, String text) {
        requireConfigured(appId, appSecret);
        if (StrUtil.isBlank(openId)) {
            throw new IllegalArgumentException("飞书接收人的 open_id 不能为空");
        }
        if (StrUtil.isBlank(text)) {
            throw new IllegalArgumentException("飞书消息内容不能为空");
        }

        Map<String, Object> body = new HashMap<>();
        body.put("receive_id", openId);
        body.put("msg_type", "interactive");
        body.put("content", JSONUtil.toJsonStr(buildCard(text)));
        String response = HttpRequest.post(MESSAGE_URL + "?receive_id_type=open_id")
                .header("Authorization", "Bearer " + getTenantAccessToken(appId, appSecret))
                .header("Content-Type", "application/json; charset=utf-8")
                .body(JSONUtil.toJsonStr(body))
                .timeout(10000)
                .execute()
                .body();
        assertSuccess(response, "发送飞书消息");
        log.info("Feishu message sent to configured recipient");
    }

    /** Uses the original message as the reply target, including group chats. */
    public void reply(AiFeishuConfigDO config, String messageId, String text) {
        // Split large answers to stay within Feishu card limits without discarding content.
        for (int offset = 0; offset < text.length();) {
            int end = Math.min(offset + 6000, text.length());
            if (end < text.length() && Character.isHighSurrogate(text.charAt(end - 1))) end--;
            Map<String,Object> body = new LinkedHashMap<>();
            body.put("msg_type", "interactive");
            body.put("content", JSONUtil.toJsonStr(buildCard(text.substring(offset,end))));
            body.put("uuid", cn.hutool.crypto.digest.DigestUtil.md5Hex(messageId+"|"+offset+"|"+text));
            String response = HttpRequest.post(MESSAGE_URL+"/"+messageId+"/reply")
                    .header("Authorization","Bearer "+getTenantAccessToken(config.getAppId(),config.getAppSecret()))
                    .header("Content-Type","application/json; charset=utf-8")
                    .body(JSONUtil.toJsonStr(body)).timeout(10000).execute().body();
            assertSuccess(response,"回复飞书消息");
            offset=end;
        }
    }

    public String botOpenId(AiFeishuConfigDO config) {
        String response=HttpRequest.get("https://open.feishu.cn/open-apis/bot/v3/info")
                .header("Authorization","Bearer "+getTenantAccessToken(config.getAppId(),config.getAppSecret()))
                .timeout(10000).execute().body();
        assertSuccess(response,"获取机器人身份");
        String id=JSONUtil.parseObj(response).getJSONObject("bot").getStr("open_id");
        if (StrUtil.isBlank(id)) throw new IllegalStateException("飞书机器人身份不可用");
        return id;
    }

    String accessToken(AiFeishuConfigDO config) {
        return getTenantAccessToken(config.getAppId(),config.getAppSecret());
    }

    /** Builds a Feishu card and promotes the first Markdown table to a native table component. */
    private Map<String, Object> buildCard(String text) {
        text = text.replace("\r\n", "\n").replace('\r', '\n');
        Map<String, Object> card = new LinkedHashMap<>();
        card.put("schema", "2.0");
        Map<String, Object> config = new LinkedHashMap<>();
        config.put("wide_screen_mode", true);
        card.put("config", config);

        Map<String, Object> header = new LinkedHashMap<>();
        header.put("template", "blue");
        header.put("title", JSONUtil.createObj().set("tag", "plain_text").set("content", "AI 会话回复"));
        card.put("header", header);

        List<Map<String, Object>> elements = new ArrayList<>();
        MarkdownTable table = findMarkdownTable(text);
        if (table == null) {
            elements.add(markdownElement(text));
        } else {
            String before = text.substring(0, table.start).trim();
            String after = text.substring(table.end).trim();
            if (StrUtil.isNotBlank(before)) {
                elements.add(markdownElement(before));
            }
            elements.add(tableElement(table));
            if (StrUtil.isNotBlank(after)) {
                elements.add(markdownElement(after));
            }
        }
        Map<String, Object> cardBody = new LinkedHashMap<>();
        cardBody.put("elements", elements);
        card.put("body", cardBody);
        return card;
    }

    private Map<String, Object> markdownElement(String content) {
        Map<String, Object> element = new LinkedHashMap<>();
        element.put("tag", "markdown");
        element.put("content", content);
        return element;
    }

    private Map<String, Object> tableElement(MarkdownTable table) {
        Map<String, Object> element = new LinkedHashMap<>();
        element.put("tag", "table");
        element.put("page_size", Math.min(Math.max(table.rows.size(), 1), 10));
        element.put("row_height", "low");
        List<Map<String, Object>> columns = new ArrayList<>();
        for (int i = 0; i < table.headers.size(); i++) {
            Map<String, Object> column = new LinkedHashMap<>();
            column.put("name", "col_" + i);
            column.put("display_name", table.headers.get(i));
            column.put("data_type", "text");
            column.put("horizontal_align", "left");
            columns.add(column);
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        for (List<String> values : table.rows) {
            Map<String, Object> row = new LinkedHashMap<>();
            for (int i = 0; i < table.headers.size(); i++) {
                row.put("col_" + i, i < values.size() ? values.get(i) : "");
            }
            rows.add(row);
        }
        element.put("columns", columns);
        element.put("rows", rows);
        return element;
    }

    private MarkdownTable findMarkdownTable(String text) {
        String[] lines = text.split("\\r?\\n", -1);
        int tableStart = -1;
        for (int i = 0; i + 1 < lines.length; i++) {
            List<String> headers = splitMarkdownRow(lines[i]);
            List<String> separator = splitMarkdownRow(lines[i + 1]);
            if (headers.size() < 2 || headers.size() != separator.size() || !isMarkdownSeparator(separator)) {
                continue;
            }
            List<List<String>> rows = new ArrayList<>();
            int endLine = i + 2;
            while (endLine < lines.length && rows.size() < 100) {
                List<String> values = splitMarkdownRow(lines[endLine]);
                if (values.size() != headers.size()) {
                    break;
                }
                rows.add(values);
                endLine++;
            }
            if (rows.isEmpty()) {
                continue;
            }
            tableStart = i;
            MarkdownTable result = new MarkdownTable();
            result.start = lineOffset(lines, tableStart);
            result.end = lineOffset(lines, endLine);
            result.headers = headers;
            result.rows = rows;
            return result;
        }
        return null;
    }

    private List<String> splitMarkdownRow(String line) {
        String value = line == null ? "" : line.trim();
        if (!value.contains("|")) {
            return new ArrayList<>();
        }
        if (value.startsWith("|")) {
            value = value.substring(1);
        }
        if (value.endsWith("|")) {
            value = value.substring(0, value.length() - 1);
        }
        String escapedPipe = "\u0001";
        String[] parts = value.replace("\\|", escapedPipe).split("\\|", -1);
        List<String> result = new ArrayList<>();
        for (String part : parts) {
            result.add(part.replace(escapedPipe, "|").trim());
        }
        return result;
    }

    private boolean isMarkdownSeparator(List<String> cells) {
        for (String cell : cells) {
            if (!cell.matches(":?-{3,}:?")) {
                return false;
            }
        }
        return true;
    }

    private int lineOffset(String[] lines, int lineIndex) {
        int offset = 0;
        for (int i = 0; i < lineIndex && i < lines.length; i++) {
            offset += lines[i].length() + 1;
        }
        return Math.min(offset, String.join("\n", lines).length());
    }

    private static class MarkdownTable {
        private int start;
        private int end;
        private List<String> headers;
        private List<List<String>> rows;
    }

    private String getTenantAccessToken(String appId, String appSecret) {
        synchronized (this) {
            if (cn.hutool.crypto.digest.DigestUtil.sha256Hex(appId+"|"+appSecret).equals(tokenAppId) && StrUtil.isNotBlank(tenantAccessToken)
                    && Instant.now().isBefore(tokenExpiresAt)) {
                return tenantAccessToken;
            }
            Map<String, String> body = new HashMap<>();
            body.put("app_id", appId);
            body.put("app_secret", appSecret);
            String response = HttpRequest.post(TOKEN_URL)
                    .header("Content-Type", "application/json; charset=utf-8")
                    .body(JSONUtil.toJsonStr(body))
                    .timeout(10000)
                    .execute()
                    .body();
            assertSuccess(response, "获取飞书 tenant_access_token");
            cn.hutool.json.JSONObject json = JSONUtil.parseObj(response);
            tenantAccessToken = json.getStr("tenant_access_token");
            long expiresIn = json.getLong("expire", 0L);
            if (StrUtil.isBlank(tenantAccessToken) || expiresIn <= 0) {
                throw new IllegalStateException("飞书 token 响应缺少有效 token 或过期时间");
            }
            tokenAppId = cn.hutool.crypto.digest.DigestUtil.sha256Hex(appId+"|"+appSecret);
            tokenExpiresAt = Instant.now().plusSeconds(Math.max(1, expiresIn - 60));
            return tenantAccessToken;
        }
    }

    private void requireConfigured(String appId, String appSecret) {
        if (StrUtil.hasBlank(appId, appSecret)) {
            throw new IllegalStateException("请先保存飞书 App ID 和 App Secret");
        }
    }

    private void assertSuccess(String response, String action) {
        cn.hutool.json.JSONObject json = JSONUtil.parseObj(response);
        if (json.getInt("code", -1) != 0) {
            throw exception(FEISHU_MESSAGE_SEND_FAIL, json.getInt("code", -1),
                    action + "：" + json.getStr("msg", "unknown"));
        }
    }
}
