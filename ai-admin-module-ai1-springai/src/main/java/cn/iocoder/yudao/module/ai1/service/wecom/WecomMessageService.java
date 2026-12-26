package cn.iocoder.yudao.module.ai1.service.wecom;

import cn.hutool.core.util.StrUtil;
import cn.hutool.http.HttpRequest;
import cn.hutool.http.HttpResponse;
import cn.hutool.json.JSONUtil;
import cn.iocoder.yudao.module.ai1.controller.admin.wecom.vo.AiWecomConfigRespVO;
import cn.iocoder.yudao.module.ai1.controller.admin.wecom.vo.AiWecomConfigSaveReqVO;
import cn.iocoder.yudao.module.ai1.dal.dataobject.wecom.AiWecomConfigDO;
import cn.iocoder.yudao.module.ai1.dal.mysql.wecom.AiWecomConfigMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import javax.annotation.Resource;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.ai1.enums.ErrorCodeConstants.*;

@Service
@Slf4j
public class WecomMessageService {
    @Resource
    private AiWecomConfigMapper wecomConfigMapper;

    public AiWecomConfigRespVO getConfig() {
        AiWecomConfigDO config = wecomConfigMapper.selectCurrent();
        AiWecomConfigRespVO result = new AiWecomConfigRespVO();
        result.setRobotName(config == null ? "AI-Admin" : config.getRobotName());
        result.setWebhookConfigured(config != null && StrUtil.isNotBlank(config.getWebhookUrl()));
        result.setReplyPushEnabled(config != null && Boolean.TRUE.equals(config.getReplyPushEnabled()));
        return result;
    }

    public void saveConfig(AiWecomConfigSaveReqVO req) {
        AiWecomConfigDO config = wecomConfigMapper.selectCurrent();
        if (config == null) {
            config = new AiWecomConfigDO();
        }
        if (StrUtil.isNotBlank(req.getWebhookUrl())) {
            String url = req.getWebhookUrl().trim();
            validateWebhook(url);
            config.setWebhookUrl(url);
        }
        if (StrUtil.isBlank(config.getWebhookUrl())) {
            throw exception(WECOM_NOT_CONFIGURED);
        }
        config.setRobotName(req.getRobotName().trim());
        config.setReplyPushEnabled(req.getReplyPushEnabled());
        if (config.getId() == null) {
            wecomConfigMapper.insert(config);
        } else {
            wecomConfigMapper.updateById(config);
        }
    }

    public void sendTest() {
        AiWecomConfigDO config = wecomConfigMapper.selectCurrent();
        if (config == null || StrUtil.isBlank(config.getWebhookUrl())) {
            throw exception(WECOM_NOT_CONFIGURED);
        }
        sendMarkdown(config.getWebhookUrl(), "### AI-Admin 企业微信机器人测试\n配置成功，这是一条测试消息。");
    }

    /** Called within the session tenant context; only opted-in tenants send replies. */
    public void sendReply(String text) {
        if (StrUtil.isBlank(text)) {
            return;
        }
        AiWecomConfigDO config = wecomConfigMapper.selectCurrent();
        if (config == null || !Boolean.TRUE.equals(config.getReplyPushEnabled())) {
            return;
        }
        sendMarkdown(config.getWebhookUrl(), "### AI 会话回复\n" + text);
    }

    void validateWebhook(String url) {
        try {
            URI uri = new URI(url);
            String query = uri.getRawQuery();
            if (!"https".equalsIgnoreCase(uri.getScheme())
                    || !"qyapi.weixin.qq.com".equalsIgnoreCase(uri.getHost())
                    || uri.getPort() != -1 || uri.getUserInfo() != null || uri.getFragment() != null
                    || !"/cgi-bin/webhook/send".equals(uri.getPath())
                    || query == null || !query.matches("key=[A-Za-z0-9_-]{1,256}")) {
                throw new IllegalArgumentException();
            }
        } catch (Exception e) {
            // Never include the credential-bearing URL in an exception.
            throw exception(WECOM_WEBHOOK_INVALID);
        }
    }

    private void sendMarkdown(String webhook, String content) {
        validateWebhook(webhook);
        List<String> parts = splitContent(content);
        for (String part : parts) {
            String response;
            try {
                response = postMarkdown(webhook, part);
            } catch (Exception e) {
                // HTTP exceptions can contain the full URL. Keep them out of logs and responses.
                throw exception(WECOM_REQUEST_FAILED);
            }
            Integer code;
            try {
                code = JSONUtil.parseObj(response).getInt("errcode");
            } catch (Exception e) {
                throw exception(WECOM_REQUEST_FAILED);
            }
            if (code == null) {
                throw exception(WECOM_REQUEST_FAILED);
            }
            if (code != 0) {
                throw exception(WECOM_SEND_FAILED, code);
            }
        }
        log.info("Enterprise WeChat message sent successfully ({} parts)", parts.size());
    }

    protected String postMarkdown(String webhook, String content) {
        String body = JSONUtil.createObj().set("msgtype", "markdown_v2")
                .set("markdown_v2", JSONUtil.createObj().set("content", content)).toString();
        try (HttpResponse response = HttpRequest.post(webhook).setFollowRedirects(false)
                .header("Content-Type", "application/json; charset=utf-8")
                .body(body).timeout(10000).execute()) {
            if (!response.isOk()) {
                throw new IllegalStateException("Enterprise WeChat HTTP request failed");
            }
            return response.body();
        }
    }

    /** Preserve Unicode characters and prefer line boundaries under the 4096-byte API limit. */
    static List<String> splitContent(String content) {
        List<String> parts = new ArrayList<>();
        int start = 0;
        while (start < content.length()) {
            int end = start;
            int byteCount = 0;
            int lastNewline = -1;
            while (end < content.length()) {
                int codePoint = content.codePointAt(end);
                int size = new String(Character.toChars(codePoint)).getBytes(StandardCharsets.UTF_8).length;
                if (byteCount + size > 4096) {
                    break;
                }
                byteCount += size;
                end += Character.charCount(codePoint);
                if (codePoint == '\n') {
                    lastNewline = end;
                }
            }
            if (end < content.length() && lastNewline > start) {
                end = lastNewline;
            }
            parts.add(content.substring(start, end));
            start = end;
        }
        return parts;
    }
}
