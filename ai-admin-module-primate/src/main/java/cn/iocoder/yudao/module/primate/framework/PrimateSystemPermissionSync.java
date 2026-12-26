package cn.iocoder.yudao.module.primate.framework;

import cn.iocoder.yudao.module.system.service.permission.RoleMenuAssignedEvent;
import cn.iocoder.yudao.module.system.service.permission.UserRoleAssignedEvent;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/** Mirrors primate permissions from the admin menu and role screens into the business SSO tables. */
@Component
public class PrimateSystemPermissionSync {
    private static final String BIZ = "primate";
    private final JdbcTemplate jdbc;

    public PrimateSystemPermissionSync(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @EventListener
    public void onRoleMenuAssigned(RoleMenuAssignedEvent event) {
        syncRole(event.getRoleId());
        List<Long> userIds = jdbc.queryForList("SELECT user_id FROM system_user_role WHERE role_id=? AND deleted=0", Long.class, event.getRoleId());
        userIds.forEach(this::syncUser);
    }

    @EventListener
    public void onUserRoleAssigned(UserRoleAssignedEvent event) {
        syncUser(event.getUserId());
    }

    /** Rebuilds the mirror once at startup, covering existing roles and users after deployment. */
    @EventListener(ApplicationReadyEvent.class)
    public void syncExistingAssignments() {
        List<Long> roleIds = jdbc.queryForList("SELECT DISTINCT r.id FROM system_role r JOIN system_role_menu rm ON rm.role_id=r.id AND rm.tenant_id=r.tenant_id AND rm.deleted=0 JOIN system_menu m ON m.id=rm.menu_id AND m.deleted=0 WHERE r.deleted=0 AND m.permission LIKE 'primate:%'", Long.class);
        roleIds.forEach(this::syncRole);
        List<Long> userIds = jdbc.queryForList("SELECT DISTINCT ur.user_id FROM system_user_role ur JOIN system_role r ON r.id=ur.role_id AND r.tenant_id=ur.tenant_id AND r.deleted=0 JOIN system_role_menu rm ON rm.role_id=r.id AND rm.tenant_id=r.tenant_id AND rm.deleted=0 JOIN system_menu m ON m.id=rm.menu_id AND m.deleted=0 WHERE ur.deleted=0 AND m.permission LIKE 'primate:%'", Long.class);
        userIds.forEach(this::syncUser);
    }

    private void syncRole(Long roleId) {
        List<Map<String, Object>> roles = jdbc.queryForList("SELECT id,tenant_id,code,name,data_scope FROM system_role WHERE id=? AND deleted=0", roleId);
        if (roles.isEmpty()) {
            return;
        }
        Map<String, Object> role = roles.get(0);
        Long tenantId = ((Number) role.get("tenant_id")).longValue();
        String roleCode = "platform_" + roleId;
        String dataScope = Integer.valueOf(1).equals(((Number) role.get("data_scope")).intValue()) ? "ALL"
                : (Integer.valueOf(5).equals(((Number) role.get("data_scope")).intValue()) ? "SELF" : "STAFF");
        jdbc.update("INSERT INTO sso_role(biz_code,tenant_id,role_code,role_name,data_scope) VALUES (?,?,?,?,?) "
                        + "ON DUPLICATE KEY UPDATE role_name=VALUES(role_name),data_scope=VALUES(data_scope)",
                BIZ, tenantId, roleCode, String.valueOf(role.get("name")), dataScope);
        Long businessRoleId = jdbc.queryForObject("SELECT id FROM sso_role WHERE biz_code=? AND tenant_id=? AND role_code=?", Long.class, BIZ, tenantId, roleCode);
        jdbc.update("DELETE FROM sso_role_menu_rel WHERE biz_code=? AND tenant_id=? AND role_id=?", BIZ, tenantId, businessRoleId);

        // Upsert only permissions represented by menu entries selected for this platform role.
        jdbc.update("INSERT INTO sso_menu(biz_code,tenant_id,parent_id,menu_name,menu_type,permission_key,path,sort) "
                        + "SELECT DISTINCT ?,?,0,m.name,m.type,m.permission,m.path,m.sort FROM system_role_menu rm "
                        + "JOIN system_menu m ON m.id=rm.menu_id AND m.deleted=0 WHERE rm.role_id=? AND rm.tenant_id=? "
                        + "AND rm.deleted=0 AND m.permission LIKE 'primate:%' "
                        + "ON DUPLICATE KEY UPDATE menu_name=VALUES(menu_name),menu_type=VALUES(menu_type),path=VALUES(path),sort=VALUES(sort)",
                BIZ, tenantId, roleId, tenantId);
        jdbc.update("INSERT IGNORE INTO sso_role_menu_rel(biz_code,tenant_id,role_id,menu_id) "
                        + "SELECT ?,?, ?,sm.id FROM system_role_menu rm JOIN system_menu m ON m.id=rm.menu_id AND m.deleted=0 "
                        + "JOIN sso_menu sm ON sm.biz_code=? AND sm.tenant_id=? AND sm.permission_key=m.permission COLLATE utf8mb4_unicode_ci "
                        + "WHERE rm.role_id=? AND rm.tenant_id=? AND rm.deleted=0 AND m.permission LIKE 'primate:%'",
                BIZ, tenantId, businessRoleId, BIZ, tenantId, roleId, tenantId);
    }

    private void syncUser(Long userId) {
        List<Map<String, Object>> users = jdbc.queryForList("SELECT id,tenant_id FROM system_users WHERE id=? AND deleted=0", userId);
        if (users.isEmpty()) {
            return;
        }
        Long tenantId = ((Number) users.get(0).get("tenant_id")).longValue();
        List<Long> roleIds = jdbc.queryForList("SELECT DISTINCT r.id FROM system_user_role ur "
                        + "JOIN system_role r ON r.id=ur.role_id AND r.tenant_id=ur.tenant_id AND r.deleted=0 "
                        + "JOIN system_role_menu rm ON rm.role_id=r.id AND rm.tenant_id=r.tenant_id AND rm.deleted=0 "
                        + "JOIN system_menu m ON m.id=rm.menu_id AND m.deleted=0 "
                        + "WHERE ur.user_id=? AND ur.tenant_id=? AND ur.deleted=0 AND m.permission LIKE 'primate:%'",
                Long.class, userId, tenantId);
        roleIds.forEach(this::syncRole);

        jdbc.update("DELETE FROM sso_user_role_rel WHERE biz_code=? AND tenant_id=? AND user_id=?", BIZ, tenantId, userId);
        jdbc.update("DELETE FROM sso_user_biz_rel WHERE biz_code=? AND tenant_id=? AND user_id=?", BIZ, tenantId, userId);
        if (roleIds.isEmpty()) {
            return;
        }
        jdbc.update("INSERT IGNORE INTO sso_user_role_rel(biz_code,tenant_id,user_id,role_id) "
                        + "SELECT ?,?, ?,br.id FROM system_user_role ur JOIN sso_role br ON br.biz_code=? AND br.tenant_id=ur.tenant_id "
                        + "AND br.role_code=CONCAT('platform_',ur.role_id) WHERE ur.user_id=? AND ur.tenant_id=? AND ur.deleted=0",
                BIZ, tenantId, userId, BIZ, userId, tenantId);
        jdbc.update("INSERT IGNORE INTO sso_user_biz_rel(user_id,biz_code,tenant_id) VALUES (?,?,?)", userId, BIZ, tenantId);
    }
}
