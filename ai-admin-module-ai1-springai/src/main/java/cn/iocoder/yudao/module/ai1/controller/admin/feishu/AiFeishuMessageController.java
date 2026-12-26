package cn.iocoder.yudao.module.ai1.controller.admin.feishu;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.ai1.controller.admin.feishu.vo.AiFeishuConfigRespVO;
import cn.iocoder.yudao.module.ai1.controller.admin.feishu.vo.AiFeishuConfigSaveReqVO;
import cn.iocoder.yudao.module.ai1.service.feishu.FeishuMessageService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.validation.annotation.Validated;

import javax.annotation.Resource;
import javax.validation.Valid;
import java.util.Map;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

@Tag(name = "管理后台 - 飞书消息")
@RestController
@RequestMapping("/ai1/feishu")
@Validated
public class AiFeishuMessageController {

    @Resource
    private FeishuMessageService messageService;

    @org.springframework.web.bind.annotation.GetMapping("/config")
    @Operation(summary = "读取飞书消息配置")
    @PreAuthorize("@ss.hasPermission('ai1:feishu:query')")
    public CommonResult<AiFeishuConfigRespVO> getConfig() {
        cn.iocoder.yudao.module.ai1.dal.dataobject.feishu.AiFeishuConfigDO config = messageService.getCurrentConfig();
        AiFeishuConfigRespVO resp = new AiFeishuConfigRespVO();
        resp.setAppId(config.getAppId());
        resp.setReceiverOpenId(config.getReceiverOpenId());
        resp.setAutoPushEnabled(Boolean.TRUE.equals(config.getAutoPushEnabled()));
        resp.setAppSecretConfigured(messageService.hasConfiguredSecret());
        return success(resp);
    }

    @org.springframework.web.bind.annotation.PutMapping("/config")
    @Operation(summary = "保存飞书消息配置")
    @PreAuthorize("@ss.hasPermission('ai1:feishu:update')")
    @cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog(sanitizeKeys={"appSecret"})
    public CommonResult<Boolean> saveConfig(@Valid @RequestBody AiFeishuConfigSaveReqVO req) {
        messageService.saveConfig(req.getAppId(), req.getAppSecret(), req.getReceiverOpenId(), req.getAutoPushEnabled());
        return success(true);
    }

    @PostMapping("/send-test")
    @Operation(summary = "向配置的飞书用户发送测试消息")
    @PreAuthorize("@ss.hasPermission('ai1:feishu:update')")
    public CommonResult<Boolean> sendTest(@RequestBody(required = false) Map<String, String> body) {
        String text = body == null ? null : body.get("text");
        if (text == null || text.trim().isEmpty()) {
            text = "AI-Admin 飞书消息发送测试成功。";
        }
        messageService.sendTextToDefaultUser(text);
        return success(true);
    }
}
