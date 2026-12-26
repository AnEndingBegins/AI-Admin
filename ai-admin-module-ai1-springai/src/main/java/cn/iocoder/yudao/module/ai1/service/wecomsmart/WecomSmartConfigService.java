package cn.iocoder.yudao.module.ai1.service.wecomsmart;

import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.module.ai1.controller.admin.wecomsmart.vo.*;
import cn.iocoder.yudao.module.ai1.dal.dataobject.wecomsmart.AiWecomSmartConfigDO;
import cn.iocoder.yudao.module.ai1.dal.mysql.wecomsmart.AiWecomSmartConfigMapper;
import cn.iocoder.yudao.module.ai1.service.agent.AiAgentService;
import cn.iocoder.yudao.module.system.dal.mysql.user.AdminUserMapper;
import cn.iocoder.yudao.module.system.dal.dataobject.user.AdminUserDO;
import org.springframework.stereotype.Service;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;
import javax.annotation.Resource;
import java.util.*;
import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.ai1.enums.ErrorCodeConstants.*;

@Service
public class WecomSmartConfigService {
    @Resource private AiWecomSmartConfigMapper aiWecomSmartConfigMapper;
    @Resource @Lazy private AiAgentService agentService;
    @Resource private AdminUserMapper adminUserMapper;
    @Resource private JdbcTemplate jdbcTemplate;
    @Resource @Lazy private WecomSmartRuntime smartRuntime;

    public AiWecomSmartRespVO getConfig() {
        AiWecomSmartConfigDO c=aiWecomSmartConfigMapper.selectCurrent();
        AiWecomSmartRespVO r=new AiWecomSmartRespVO();
        r.setName(c==null?"AI-Admin 智能机器人":c.getName());
        r.setBotId(c==null?"":c.getBotId());
        r.setAgentId(c==null?null:c.getAgentId());
        r.setEnabled(c!=null && Boolean.TRUE.equals(c.getEnabled()));
        r.setSecretConfigured(c!=null && StrUtil.isNotBlank(c.getSecret()));
        return r;
    }
    public void save(AiWecomSmartSaveReqVO req) {
        agentService.validateAgentUsable(req.getAgentId(),SecurityFrameworkUtils.getLoginUserId());
        AiWecomSmartConfigDO c=aiWecomSmartConfigMapper.selectCurrent();
        if(c==null)c=new AiWecomSmartConfigDO();
        if(!Objects.equals(c.getBotId(),req.getBotId()) && StrUtil.isBlank(req.getSecret()))
            throw exception(WECOM_SMART_SECRET_REQUIRED);
        if(StrUtil.isNotBlank(req.getSecret()))c.setSecret(req.getSecret().trim());
        if(StrUtil.isBlank(c.getSecret()))throw exception(WECOM_SMART_SECRET_REQUIRED);
        c.setName(req.getName().trim());c.setBotId(req.getBotId());c.setAgentId(req.getAgentId());c.setEnabled(req.getEnabled());
        if(c.getId()==null)aiWecomSmartConfigMapper.insert(c);else aiWecomSmartConfigMapper.updateById(c);
        smartRuntime.refresh();
    }
    public void setEnabled(boolean enabled) {
        AiWecomSmartConfigDO c=aiWecomSmartConfigMapper.selectCurrent();
        if(c==null || StrUtil.isBlank(c.getSecret()))throw exception(WECOM_SMART_SECRET_REQUIRED);
        if(enabled)agentService.validateAgentUsable(c.getAgentId(),SecurityFrameworkUtils.getLoginUserId());
        c.setEnabled(enabled);aiWecomSmartConfigMapper.updateById(c);
        smartRuntime.refresh(c.getId());
    }
    public Map<String,Object> status() {
        AiWecomSmartConfigDO c=aiWecomSmartConfigMapper.selectCurrent();
        return smartRuntime.status(c==null?null:c.getId());
    }
    public List<Map<String,Object>> bindings() {
        return jdbcTemplate.queryForList("SELECT b.wecom_user_id AS wecomUserId,b.user_id AS userId,u.nickname AS nickname FROM ai1_wecom_smart_binding b LEFT JOIN system_users u ON u.id=b.user_id AND u.tenant_id=b.tenant_id AND u.deleted=0 WHERE b.tenant_id=? ORDER BY b.id",TenantContextHolder.getRequiredTenantId());
    }
    public void bind(AiWecomSmartBindingReqVO req) {
        AdminUserDO user=adminUserMapper.selectById(req.getUserId());
        if(user==null || !Objects.equals(user.getTenantId(),TenantContextHolder.getRequiredTenantId()) || !Integer.valueOf(0).equals(user.getStatus()))
            throw exception(WECOM_SMART_USER_INVALID);
        jdbcTemplate.update("INSERT INTO ai1_wecom_smart_binding(tenant_id,wecom_user_id,user_id) VALUES(?,?,?) ON DUPLICATE KEY UPDATE user_id=VALUES(user_id)",TenantContextHolder.getRequiredTenantId(),req.getWecomUserId().trim(),req.getUserId());
    }
    public void unbind(String wecomUserId) {
        jdbcTemplate.update("DELETE FROM ai1_wecom_smart_binding WHERE tenant_id=? AND wecom_user_id=?",TenantContextHolder.getRequiredTenantId(),wecomUserId);
    }
}
