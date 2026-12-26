package cn.iocoder.yudao.module.ai1.controller.admin.wecomsmart;
import cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.ai1.controller.admin.wecomsmart.vo.*;
import cn.iocoder.yudao.module.ai1.service.wecomsmart.WecomSmartConfigService;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import javax.annotation.Resource;
import javax.validation.Valid;
import java.util.*;
import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
@RestController
@RequestMapping("/ai1/wecom-smart")
@Tag(name="管理后台 - 企业微信智能机器人")
@Validated
public class AiWecomSmartController {
    @Resource private WecomSmartConfigService wecomSmartConfigService;
    @GetMapping("/config") @PreAuthorize("@ss.hasPermission('ai1:wecom-smart:query')")
    public CommonResult<AiWecomSmartRespVO> getConfig(){return success(wecomSmartConfigService.getConfig());}
    @PutMapping("/config") @PreAuthorize("@ss.hasPermission('ai1:wecom-smart:update')")
    @ApiAccessLog(sanitizeKeys={"secret"})
    public CommonResult<Boolean> save(@Valid @RequestBody AiWecomSmartSaveReqVO req){wecomSmartConfigService.save(req);return success(true);}
    @GetMapping("/status") @PreAuthorize("@ss.hasPermission('ai1:wecom-smart:query')")
    public CommonResult<Map<String,Object>> status(){return success(wecomSmartConfigService.status());}
    @PostMapping("/connect") @PreAuthorize("@ss.hasPermission('ai1:wecom-smart:update')")
    public CommonResult<Boolean> connect(){wecomSmartConfigService.setEnabled(true);return success(true);}
    @PostMapping("/disconnect") @PreAuthorize("@ss.hasPermission('ai1:wecom-smart:update')")
    public CommonResult<Boolean> disconnect(){wecomSmartConfigService.setEnabled(false);return success(true);}
    @GetMapping("/bindings") @PreAuthorize("@ss.hasPermission('ai1:wecom-smart:query')")
    public CommonResult<List<Map<String,Object>>> bindings(){return success(wecomSmartConfigService.bindings());}
    @PutMapping("/binding") @PreAuthorize("@ss.hasPermission('ai1:wecom-smart:update')")
    public CommonResult<Boolean> bind(@Valid @RequestBody AiWecomSmartBindingReqVO req){wecomSmartConfigService.bind(req);return success(true);}
    @DeleteMapping("/binding") @PreAuthorize("@ss.hasPermission('ai1:wecom-smart:update')")
    public CommonResult<Boolean> unbind(@RequestParam String wecomUserId){wecomSmartConfigService.unbind(wecomUserId);return success(true);}
}
