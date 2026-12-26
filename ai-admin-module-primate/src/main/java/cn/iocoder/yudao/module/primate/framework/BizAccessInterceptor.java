package cn.iocoder.yudao.module.primate.framework;

import cn.iocoder.yudao.framework.security.core.LoginUser;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

/** Runs after the platform JWT security filter and before controller permission checks. */
@Component
public class BizAccessInterceptor implements HandlerInterceptor {
    private final JdbcTemplate jdbcTemplate;
    public BizAccessInterceptor(JdbcTemplate jdbcTemplate) { this.jdbcTemplate = jdbcTemplate; }
    @Override public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String uri = request.getRequestURI();
        if (!uri.startsWith("/api/biz/")) return true;
        String[] parts = uri.split("/");
        if (parts.length < 4) { response.setStatus(403); return false; }
        LoginUser loginUser = SecurityFrameworkUtils.getLoginUser();
        long tenantId=loginUser==null||loginUser.getTenantId()==null?1L:loginUser.getTenantId();
        if (loginUser == null || jdbcTemplate.queryForObject("SELECT COUNT(1) FROM sso_user_biz_rel WHERE user_id=? AND biz_code=? AND tenant_id=?", Integer.class, loginUser.getId(), parts[3], tenantId) == 0) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return false;
        }
        return true;
    }
}
