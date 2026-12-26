package cn.iocoder.yudao.module.system.service.permission;

/** Published after a platform role's menu assignments have been replaced. */
public class RoleMenuAssignedEvent {
    private final Long roleId;

    public RoleMenuAssignedEvent(Long roleId) {
        this.roleId = roleId;
    }

    public Long getRoleId() {
        return roleId;
    }
}
