package cn.iocoder.yudao.module.primate.framework;

import cn.iocoder.yudao.framework.security.core.LoginUser;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Permission keys are resolved only through roles and menus in the primate business domain. */
@Component("primatePermission")
public class PrimatePermissionEvaluator {
    private final JdbcTemplate jdbcTemplate;
    public PrimatePermissionEvaluator(JdbcTemplate jdbcTemplate) { this.jdbcTemplate = jdbcTemplate; }
    public boolean hasPermission(String permissionKey) {
        LoginUser user = SecurityFrameworkUtils.getLoginUser();
        if (user == null) return false;
        long tenantId=user.getTenantId()==null?1L:user.getTenantId();
        Integer count = jdbcTemplate.queryForObject("SELECT COUNT(1) FROM sso_user_role_rel ur JOIN sso_role_menu_rel rm ON rm.biz_code=ur.biz_code AND rm.role_id=ur.role_id AND rm.tenant_id=ur.tenant_id JOIN sso_menu m ON m.biz_code=rm.biz_code AND m.id=rm.menu_id AND m.tenant_id=rm.tenant_id WHERE ur.user_id=? AND ur.biz_code='primate' AND ur.tenant_id=? AND m.permission_key=?", Integer.class, user.getId(), tenantId, permissionKey);
        return count != null && count > 0;
    }
}
