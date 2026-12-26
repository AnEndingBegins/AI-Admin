package cn.iocoder.yudao.module.primate.framework;

import cn.iocoder.yudao.framework.datapermission.core.rule.DataPermissionRule;
import cn.iocoder.yudao.framework.security.core.LoginUser;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import net.sf.jsqlparser.expression.Alias;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import java.util.Collections;
import java.util.Set;

/** SQL-level row scope for animal queries and writes. Only a primate ALL role bypasses the owner predicate. */
@Component
public class PrimateAnimalDataPermissionRule implements DataPermissionRule {
    private final JdbcTemplate jdbcTemplate;
    public PrimateAnimalDataPermissionRule(JdbcTemplate jdbcTemplate) { this.jdbcTemplate = jdbcTemplate; }
    @Override public Set<String> getTableNames() { return Collections.singleton("primate_animal"); }
    @Override public Expression getExpression(String tableName, Alias alias) {
        LoginUser user = SecurityFrameworkUtils.getLoginUser();
        if (user == null) return expression("1 = 0");
        long tenantId=user.getTenantId()==null?1L:user.getTenantId();
        Integer all = jdbcTemplate.queryForObject("SELECT COUNT(1) FROM sso_user_role_rel ur JOIN sso_role r ON r.id=ur.role_id AND r.biz_code=ur.biz_code AND r.tenant_id=ur.tenant_id WHERE ur.user_id=? AND ur.biz_code='primate' AND ur.tenant_id=? AND r.data_scope='ALL'", Integer.class, user.getId(), tenantId);
        if (all != null && all > 0) return null;
        String prefix = alias == null ? "" : alias.getName() + ".";
        return expression("(" + prefix + "assigned_user_id=" + user.getId() + " OR (" + prefix + "owner_type='FOSTER' AND EXISTS (SELECT 1 FROM primate_customer pc WHERE pc.id=" + prefix + "owner_customer_id AND pc.user_id=" + user.getId() + " AND pc.biz_code='primate' AND pc.tenant_id=" + tenantId + ")))");
    }
    private Expression expression(String sql) {
        try { return CCJSqlParserUtil.parseCondExpression(sql); }
        catch (Exception e) { throw new IllegalStateException("Failed to build primate data scope", e); }
    }
}
