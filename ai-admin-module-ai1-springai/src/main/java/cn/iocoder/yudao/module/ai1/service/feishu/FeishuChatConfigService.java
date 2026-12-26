package cn.iocoder.yudao.module.ai1.service.feishu;

import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.module.ai1.controller.admin.feishu.vo.*;
import cn.iocoder.yudao.module.ai1.dal.dataobject.feishu.AiFeishuConfigDO;
import cn.iocoder.yudao.module.ai1.dal.mysql.feishu.AiFeishuConfigMapper;
import cn.iocoder.yudao.module.ai1.service.agent.AiAgentService;
import cn.iocoder.yudao.module.system.dal.mysql.user.AdminUserMapper;
import cn.iocoder.yudao.module.system.dal.dataobject.user.AdminUserDO;
import org.springframework.stereotype.Service;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;
import javax.annotation.Resource;
import java.util.*;

@Service
public class FeishuChatConfigService {
    @Resource private AiFeishuConfigMapper aiFeishuConfigMapper;
    @Resource @Lazy private AiAgentService agentService;
    @Resource private AdminUserMapper adminUserMapper;
    @Resource private JdbcTemplate jdbcTemplate;
    @Resource @Lazy private FeishuChatRuntime smartRuntime;

    public Map<String,Object> getConfig() {
        AiFeishuConfigDO c=aiFeishuConfigMapper.selectCurrent();
        Map<String,Object> r=new LinkedHashMap<>();
        r.put("agentId",c==null?null:c.getAgentId());
        r.put("enabled",c!=null && Boolean.TRUE.equals(c.getChatEnabled()));
        return r;
    }
    public void save(AiFeishuChatSaveReqVO req) {
        agentService.validateAgentUsable(req.getAgentId(),SecurityFrameworkUtils.getLoginUserId());
        AiFeishuConfigDO c=requireConfig();
        if(Boolean.TRUE.equals(req.getEnabled()))validateExclusiveApp(c);
        c.setAgentId(req.getAgentId());c.setChatEnabled(req.getEnabled());
        aiFeishuConfigMapper.updateById(c);smartRuntime.refresh(c.getId());
    }
    private AiFeishuConfigDO requireConfig() {
        AiFeishuConfigDO c=aiFeishuConfigMapper.selectCurrent();
        if(c==null || StrUtil.hasBlank(c.getAppId(),c.getAppSecret()))
            throw new IllegalArgumentException("请先保存飞书 App ID 和 App Secret");
        return c;
    }
    public void setEnabled(boolean enabled) {
        AiFeishuConfigDO c=requireConfig();
        if(enabled){
            if(c.getAgentId()==null)throw new IllegalArgumentException("请先选择并保存 Agent");
            agentService.validateAgentUsable(c.getAgentId(),SecurityFrameworkUtils.getLoginUserId());
            validateExclusiveApp(c);
        }
        c.setChatEnabled(enabled);aiFeishuConfigMapper.updateById(c);smartRuntime.refresh(c.getId());
    }
    private void validateExclusiveApp(AiFeishuConfigDO config) {
        Long count=cn.iocoder.yudao.framework.tenant.core.util.TenantUtils.executeIgnore(()->
                aiFeishuConfigMapper.selectCount(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<AiFeishuConfigDO>()
                        .eq(AiFeishuConfigDO::getAppId,config.getAppId()).eq(AiFeishuConfigDO::getChatEnabled,true)
                        .ne(AiFeishuConfigDO::getId,config.getId())));
        if(count!=null && count>0)throw new IllegalArgumentException("此飞书应用已启用双向对话，请使用独立应用或先停用原连接");
    }
    public Map<String,Object> status() {
        AiFeishuConfigDO c=aiFeishuConfigMapper.selectCurrent();
        return smartRuntime.status(c==null?null:c.getId());
    }
    public List<Map<String,Object>> bindings() {
        if(aiFeishuConfigMapper.selectCurrent()==null)return Collections.emptyList();
        return jdbcTemplate.queryForList("SELECT b.open_id AS openId,b.user_id AS userId,u.nickname AS nickname FROM ai1_feishu_chat_binding b LEFT JOIN system_users u ON u.id=b.user_id AND u.tenant_id=b.tenant_id AND u.deleted=0 WHERE b.tenant_id=? AND b.app_id=? ORDER BY b.id",TenantContextHolder.getRequiredTenantId(),requireConfig().getAppId());
    }
    public void bind(AiFeishuBindingReqVO req) {
        AdminUserDO user=adminUserMapper.selectById(req.getUserId());
        if(user==null || !Objects.equals(user.getTenantId(),TenantContextHolder.getRequiredTenantId()) || !Integer.valueOf(0).equals(user.getStatus()))
            throw new IllegalArgumentException("请选择本租户内启用的项目账号");
        jdbcTemplate.update("INSERT INTO ai1_feishu_chat_binding(tenant_id,app_id,open_id,user_id) VALUES(?,?,?,?) ON DUPLICATE KEY UPDATE user_id=VALUES(user_id)",TenantContextHolder.getRequiredTenantId(),requireConfig().getAppId(),req.getOpenId().trim(),req.getUserId());
    }
    public void unbind(String openId) {
        jdbcTemplate.update("DELETE FROM ai1_feishu_chat_binding WHERE tenant_id=? AND app_id=? AND open_id=?",TenantContextHolder.getRequiredTenantId(),requireConfig().getAppId(),openId);
    }
}
