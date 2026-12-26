package cn.iocoder.yudao.module.primate.controller.admin.sso;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.primate.service.workflow.PrimateWorkflowService;
import cn.iocoder.yudao.module.system.controller.admin.auth.vo.AuthLoginReqVO;
import cn.iocoder.yudao.module.system.controller.admin.auth.vo.AuthLoginRespVO;
import cn.iocoder.yudao.module.system.dal.dataobject.user.AdminUserDO;
import cn.iocoder.yudao.module.system.service.auth.AdminAuthService;
import cn.iocoder.yudao.module.system.service.user.AdminUserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.*;
import javax.annotation.security.PermitAll;
import javax.annotation.Resource;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.ArrayList;
import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

/** SSO domain discovery endpoints reuse platform JWT login; /api/sso/login remains the platform login. */
@Tag(name="管理后台 - 业务域与菜单")
@RestController
@RequestMapping("/api/sso")
public class PrimateSsoController {
    @Resource private PrimateWorkflowService service;
    @Resource private AdminAuthService authService;
    @Resource private AdminUserService userService;
    @PostMapping("/login") @PermitAll @Operation(summary="使用平台账号登录并签发 JWT")
    public CommonResult<Map<String,Object>> login(@RequestBody @javax.validation.Valid AuthLoginReqVO req) {
        AuthLoginRespVO token=authService.login(req); AdminUserDO user=userService.getUser(token.getUserId());
        Map<String,Object> userInfo=new LinkedHashMap<>(); userInfo.put("id",user.getId()); userInfo.put("username",user.getUsername()); userInfo.put("nickname",user.getNickname()); userInfo.put("avatar",user.getAvatar()); userInfo.put("deptId",user.getDeptId()); userInfo.put("email",user.getEmail());
        Map<String,Object> result=new LinkedHashMap<>(); result.put("userId",token.getUserId()); result.put("accessToken",token.getAccessToken()); result.put("refreshToken",token.getRefreshToken()); result.put("expiresTime",token.getExpiresTime()); result.put("user",userInfo); return success(result);
    }
    @GetMapping("/biz/list") @Operation(summary="当前用户可访问业务域")
    public CommonResult<List<Map<String,Object>>> bizList() { return success(service.accessibleBiz()); }
    @GetMapping("/menu/list") @Operation(summary="业务域菜单列表")
    public CommonResult<List<Map<String,Object>>> menu(@RequestParam(defaultValue="primate") String biz_code) {
        boolean allowed=service.accessibleBiz().stream().anyMatch(x->biz_code.equals(x.get("biz_code")));
        if(!allowed) throw new IllegalStateException("无业务域访问权限");
        List<Map<String,Object>> flat=service.menu(biz_code); Map<Long,Map<String,Object>> nodes=new LinkedHashMap<>();
        for(Map<String,Object> row:flat) { Map<String,Object> node=new LinkedHashMap<>(row); node.put("children",new ArrayList<Map<String,Object>>()); nodes.put(((Number)row.get("id")).longValue(),node); }
        List<Map<String,Object>> roots=new ArrayList<>();
        for(Map<String,Object> row:flat) { long parent=((Number)row.get("parent_id")).longValue(); Map<String,Object> node=nodes.get(((Number)row.get("id")).longValue()); if(parent==0||!nodes.containsKey(parent)) roots.add(node); else ((List<Map<String,Object>>)nodes.get(parent).get("children")).add(node); }
        return success(roots);
    }
}
