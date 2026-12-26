package cn.iocoder.yudao.module.ai1.service.feishu;

import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.digest.DigestUtil;
import cn.hutool.json.JSONObject;
import cn.iocoder.yudao.framework.security.core.LoginUser;
import cn.iocoder.yudao.framework.tenant.core.util.TenantUtils;
import cn.iocoder.yudao.framework.tenant.core.service.TenantFrameworkService;
import cn.iocoder.yudao.module.ai1.controller.admin.session.vo.session.AiSessionCreateMyReqVO;
import cn.iocoder.yudao.module.ai1.controller.admin.session.vo.message.AiSessionMessageSendReqVO;
import cn.iocoder.yudao.module.ai1.dal.dataobject.session.AiSessionMessageDO;
import cn.iocoder.yudao.module.ai1.dal.dataobject.feishu.AiFeishuConfigDO;
import cn.iocoder.yudao.module.ai1.service.session.*;
import cn.iocoder.yudao.module.ai1.util.AiSessionUtils;
import cn.iocoder.yudao.module.system.dal.dataobject.user.AdminUserDO;
import org.redisson.api.RedissonClient;
import org.redisson.api.RLock;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.*;
import org.springframework.stereotype.Service;
import org.springframework.context.annotation.Lazy;
import lombok.extern.slf4j.Slf4j;
import javax.annotation.Resource;
import javax.annotation.PreDestroy;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;

@Service
@Slf4j
public class FeishuChatBridge {
    @Resource @Lazy private AiSessionService sessionService;
    @Resource @Lazy private cn.iocoder.yudao.module.ai1.service.agent.AiAgentService agentService;
    @Resource @Lazy private AiSessionMessageService sessionMessageService;
    @Resource private JdbcTemplate jdbcTemplate;
    @Resource private TenantFrameworkService tenantFrameworkService;
    @Resource private StringRedisTemplate stringRedisTemplate;
    @Resource private RedissonClient redissonClient;
    private final ThreadPoolExecutor workers=new ThreadPoolExecutor(2,4,60,TimeUnit.SECONDS,new SynchronousQueue<>(),r->{Thread t=new Thread(r,"feishu-chat-message");t.setDaemon(true);return t;});

    public void receive(FeishuChatConnection connection,JSONObject frame){
        AiFeishuConfigDO config=connection.getConfig();JSONObject body=frame.getJSONObject("body");
        String req=frame.getJSONObject("headers").getStr("req_id");String stream="stream_"+UUID.randomUUID();
        JSONObject from=body.getJSONObject("from");String sender=from==null?"":from.getStr("userid","");
        String msgId=body.getStr("msgid","");
        if(StrUtil.hasBlank(sender,msgId))return;
        String dedup="ai1:feishu-chat:msg:"+config.getId()+":"+DigestUtil.sha256Hex(msgId);
        // A Redis failure propagates to the SDK's negative acknowledgement, allowing delivery retry.
        if(!Boolean.TRUE.equals(stringRedisTemplate.opsForValue().setIfAbsent(dedup,"1",Duration.ofDays(1))))return;
        try{
            workers.execute(()->TenantUtils.execute(config.getTenantId(),()->{
                try{reply(connection,req,stream,"正在处理，请稍候…",false);process(connection,req,stream,sender,body);}
                catch(Exception e){log.warn("[FeishuChatBridge][消息处理或回复未完成，配置({})]",config.getId());}
            }));
        }catch(RejectedExecutionException e){
            stringRedisTemplate.delete(dedup);
            // Let Feishu retry delivery; never acknowledge and silently drop an overloaded request.
            throw e;
        }
    }
    void process(FeishuChatConnection connection,String req,String stream,String sender,JSONObject body){
        SecurityContext previous=SecurityContextHolder.getContext();RLock lock=null;Long sessionId=null;Long messageId=null;
        try{
            AiFeishuConfigDO config=connection.getConfig();
            tenantFrameworkService.validTenant(config.getTenantId());
            if(!"text".equals(body.getStr("msgtype"))){reply(connection,req,stream,"目前支持文字提问，请发送文字消息。",true);return;}
            JSONObject textBody=body.getJSONObject("text");String content=textBody==null?"":textBody.getStr("content","").trim();
            if(content.isEmpty() || content.length()>20000){reply(connection,req,stream,"请发送 1 至 20000 个字符的文字问题。",true);return;}
            AdminUserDO user=resolveUser(config.getTenantId(),config.getAppId(),sender);
            if(user==null){reply(connection,req,stream,"请管理员在飞书双向对话配置中绑定你的飞书 open_id："+sender,true);return;}
            LoginUser principal=new LoginUser();principal.setId(user.getId());principal.setUserType(2);principal.setTenantId(config.getTenantId());
            Map<String,String> info=new HashMap<>();info.put("nickname",user.getNickname());if(user.getDeptId()!=null)info.put("deptId",String.valueOf(user.getDeptId()));principal.setInfo(info);
            SecurityContext context=SecurityContextHolder.createEmptyContext();context.setAuthentication(new UsernamePasswordAuthenticationToken(principal,null,Collections.emptyList()));SecurityContextHolder.setContext(context);
            String key=conversationKey(config,body,sender,user.getId());
            lock=redissonClient.getLock("ai1:feishu-chat:conversation:"+key);
            if(!lock.tryLock()){reply(connection,req,stream,"你上一条问题还在处理中，请稍后再发送。",true);return;}
            if("/clear".equals(content)){
                jdbcTemplate.update("DELETE FROM ai1_feishu_chat_session WHERE tenant_id=? AND conversation_key=?",config.getTenantId(),key);
                reply(connection,req,stream,"已开启新上下文，下一条问题会创建新会话。",true);return;
            }
            sessionId=obtainSession(config,key,user.getId());
            AiSessionMessageSendReqVO input=new AiSessionMessageSendReqVO();input.setSessionId(sessionId);input.setContent(content);input.setWebSearch(false);
            messageId=sessionMessageService.submitSessionMessage(user.getId(),input);
            long deadline=System.currentTimeMillis()+300000;
            while(connection.isActive() && System.currentTimeMillis()<deadline && !Thread.currentThread().isInterrupted()){
                AiSessionMessageDO message=sessionMessageService.getSessionMessage(messageId);
                if(message!=null && !Integer.valueOf(0).equals(message.getStatus())){
                    tenantFrameworkService.validTenant(config.getTenantId());
                    agentService.validateAgentUsable(config.getAgentId(),user.getId());
                    AdminUserDO current=resolveUser(config.getTenantId(),config.getAppId(),sender);
                    if(current==null || !Objects.equals(current.getId(),user.getId())){reply(connection,req,stream,"账号绑定已变更，本次结果未发送。",true);return;}
                    if(Integer.valueOf(1).equals(message.getStatus())){
                        String result=AiSessionUtils.getText(message.getParts());
                        reply(connection,req,stream,StrUtil.isBlank(result)?"本次没有生成可发送的文字结果。":result,true);
                    }else reply(connection,req,stream,"本次生成未完成，请在管理后台查看会话状态后重试。",true);
                    return;
                }

                Thread.sleep(1000);
            }
            sessionMessageService.stopSessionMessageMy(user.getId(),sessionId);
            if(connection.isActive())reply(connection,req,stream,"本次处理超时，已停止生成，请缩小统计范围后重试。",true);
        }catch(Exception e){
            if(e instanceof InterruptedException)Thread.currentThread().interrupt();
            if(connection.isActive())try{reply(connection,req,stream,"请求未完成，请检查账号绑定、Agent 可用权限或后台会话记录。",true);}catch(Exception ignored){}
            log.warn("[FeishuChatBridge][配置({}) 会话({}) 消息({}) 处理失败]",connection.getConfig().getId(),sessionId,messageId);
        }finally{
            if(lock!=null && lock.isHeldByCurrentThread())lock.unlock();
            SecurityContextHolder.setContext(previous);
        }
    }
    private void reply(FeishuChatConnection c,String req,String stream,String text,boolean finish)throws Exception{
        c.reply(req,stream,text,finish).get(8,TimeUnit.SECONDS);
    }
    AdminUserDO resolveUser(Long tenantId,String appId,String sender){
        List<Long> ids=jdbcTemplate.queryForList("SELECT user_id FROM ai1_feishu_chat_binding WHERE tenant_id=? AND app_id=? AND open_id=?",Long.class,tenantId,appId,sender);
        if(ids.isEmpty())return null;
        List<Map<String,Object>> users=jdbcTemplate.queryForList("SELECT id,tenant_id,status,nickname,dept_id FROM system_users WHERE id=? AND tenant_id=? AND deleted=0",ids.get(0),tenantId);
        if(users.isEmpty() || ((Number)users.get(0).get("status")).intValue()!=0)return null;
        Map<String,Object> row=users.get(0);AdminUserDO user=new AdminUserDO();
        user.setId(((Number)row.get("id")).longValue());user.setTenantId(tenantId);user.setStatus(0);user.setNickname(String.valueOf(row.get("nickname")));
        if(row.get("dept_id")!=null)user.setDeptId(((Number)row.get("dept_id")).longValue());
        return user;
    }
    static String conversationKey(AiFeishuConfigDO c,JSONObject body,String sender,Long userId){
        return DigestUtil.sha256Hex(c.getTenantId()+"|"+c.getId()+"|"+c.getAppId()+"|"+c.getAgentId()+"|"+body.getStr("chattype","")+"|"+body.getStr("chatid","")+"|"+sender+"|"+userId);
    }
    private Long obtainSession(AiFeishuConfigDO c,String key,Long userId){
        List<Long> ids=jdbcTemplate.queryForList("SELECT session_id FROM ai1_feishu_chat_session WHERE tenant_id=? AND conversation_key=?",Long.class,c.getTenantId(),key);
        if(!ids.isEmpty()){
            try{sessionService.validateSessionMy(userId,ids.get(0));return ids.get(0);}catch(Exception ignored){}
            jdbcTemplate.update("DELETE FROM ai1_feishu_chat_session WHERE tenant_id=? AND conversation_key=?",c.getTenantId(),key);
        }
        AiSessionCreateMyReqVO req=new AiSessionCreateMyReqVO();req.setAgentId(c.getAgentId());Long id=sessionService.createSessionMy(userId,req);
        jdbcTemplate.update("INSERT INTO ai1_feishu_chat_session(tenant_id,conversation_key,session_id) VALUES(?,?,?)",c.getTenantId(),key,id);
        return id;
    }
    @PreDestroy public void shutdown(){workers.shutdownNow();}
}
