package cn.iocoder.yudao.module.ai1.controller.admin.wecom;

import cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.ai1.controller.admin.wecom.vo.AiWecomConfigRespVO;
import cn.iocoder.yudao.module.ai1.controller.admin.wecom.vo.AiWecomConfigSaveReqVO;
import cn.iocoder.yudao.module.ai1.service.wecom.WecomMessageService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import javax.annotation.Resource;
import javax.validation.Valid;
import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

@Tag(name = "管理后台 - 企业微信机器人")
@RestController
@RequestMapping("/ai1/wecom")
@Validated
public class AiWecomController {
    @Resource
    private WecomMessageService messageService;

    @GetMapping("/config")
    @Operation(summary = "读取企业微信机器人配置")
    @PreAuthorize("@ss.hasPermission('ai1:wecom:query')")
    public CommonResult<AiWecomConfigRespVO> getConfig() {
        return success(messageService.getConfig());
    }

    @PutMapping("/config")
    @Operation(summary = "保存企业微信机器人配置")
    @PreAuthorize("@ss.hasPermission('ai1:wecom:update')")
    @ApiAccessLog(sanitizeKeys = {"webhookUrl"})
    public CommonResult<Boolean> saveConfig(@Valid @RequestBody AiWecomConfigSaveReqVO req) {
        messageService.saveConfig(req);
        return success(true);
    }

    @PostMapping("/send-test")
    @Operation(summary = "发送企业微信机器人测试消息")
    @PreAuthorize("@ss.hasPermission('ai1:wecom:update')")
    public CommonResult<Boolean> sendTest() {
        messageService.sendTest();
        return success(true);
    }
}
