package cn.iocoder.yudao.module.ai1.controller.admin.feishu;
import cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.ai1.controller.admin.feishu.vo.*;
import cn.iocoder.yudao.module.ai1.service.feishu.FeishuChatConfigService;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import javax.annotation.Resource;
import javax.validation.Valid;
import java.util.*;
import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
@RestController
@RequestMapping("/ai1/feishu")
@Tag(name="管理后台 - 飞书双向对话")
@Validated
public class AiFeishuChatController {
    @Resource private FeishuChatConfigService feishuChatConfigService;
    @GetMapping("/chat-config") @PreAuthorize("@ss.hasPermission('ai1:feishu:query')")
    public CommonResult<Map<String,Object>> getConfig(){return success(feishuChatConfigService.getConfig());}
    @PutMapping("/chat-config") @PreAuthorize("@ss.hasPermission('ai1:feishu:update')")
    @ApiAccessLog(sanitizeKeys={"secret"})
    public CommonResult<Boolean> save(@Valid @RequestBody AiFeishuChatSaveReqVO req){feishuChatConfigService.save(req);return success(true);}
    @GetMapping("/status") @PreAuthorize("@ss.hasPermission('ai1:feishu:query')")
    public CommonResult<Map<String,Object>> status(){return success(feishuChatConfigService.status());}
    @PostMapping("/connect") @PreAuthorize("@ss.hasPermission('ai1:feishu:update')")
    public CommonResult<Boolean> connect(){feishuChatConfigService.setEnabled(true);return success(true);}
    @PostMapping("/disconnect") @PreAuthorize("@ss.hasPermission('ai1:feishu:update')")
    public CommonResult<Boolean> disconnect(){feishuChatConfigService.setEnabled(false);return success(true);}
    @GetMapping("/bindings") @PreAuthorize("@ss.hasPermission('ai1:feishu:query')")
    public CommonResult<List<Map<String,Object>>> bindings(){return success(feishuChatConfigService.bindings());}
    @PutMapping("/binding") @PreAuthorize("@ss.hasPermission('ai1:feishu:update')")
    public CommonResult<Boolean> bind(@Valid @RequestBody AiFeishuBindingReqVO req){feishuChatConfigService.bind(req);return success(true);}
    @DeleteMapping("/binding") @PreAuthorize("@ss.hasPermission('ai1:feishu:update')")
    public CommonResult<Boolean> unbind(@RequestParam String openId){feishuChatConfigService.unbind(openId);return success(true);}
}
