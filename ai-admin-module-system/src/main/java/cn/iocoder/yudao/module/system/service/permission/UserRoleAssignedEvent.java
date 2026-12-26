package cn.iocoder.yudao.module.system.service.permission;

/** Published after a platform user's role assignments have been replaced. */
public class UserRoleAssignedEvent {
    private final Long userId;

    public UserRoleAssignedEvent(Long userId) {
        this.userId = userId;
    }

    public Long getUserId() {
        return userId;
    }
}
