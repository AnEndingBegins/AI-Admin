package cn.iocoder.yudao.module.ai1.service.feishu;

import cn.iocoder.yudao.framework.tenant.core.util.TenantUtils;
import cn.iocoder.yudao.module.ai1.dal.dataobject.feishu.AiFeishuConfigDO;
import cn.iocoder.yudao.module.ai1.dal.mysql.feishu.AiFeishuConfigMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.springframework.context.SmartLifecycle;
import org.springframework.context.annotation.Lazy;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;
import lombok.extern.slf4j.Slf4j;
import javax.annotation.Resource;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;

@Component
@Slf4j
public class FeishuChatRuntime implements SmartLifecycle {
    @Resource private AiFeishuConfigMapper aiFeishuConfigMapper;
    @Resource @Lazy private FeishuChatBridge smartBridge;
    @Resource private StringRedisTemplate stringRedisTemplate;
    private final Map<Long,Holder> connections=new ConcurrentHashMap<>();
    @Resource private FeishuMessageService messageService;
    private volatile boolean running;
    private ScheduledExecutorService scheduler;
    private static final DefaultRedisScript<Long> RENEW=new DefaultRedisScript<>("if redis.call('get',KEYS[1]) == ARGV[1] then return redis.call('expire',KEYS[1],20) else return 0 end",Long.class);
    private static final DefaultRedisScript<Long> RELEASE=new DefaultRedisScript<>("if redis.call('get',KEYS[1]) == ARGV[1] then return redis.call('del',KEYS[1]) else return 0 end",Long.class);
    private static class Holder {
        final AiFeishuConfigDO config;final String token=UUID.randomUUID().toString();
        volatile FeishuChatConnection connection;volatile long retryAt;int failures;
        Holder(AiFeishuConfigDO config){this.config=config;}
    }
    @Override public void start(){
        scheduler=Executors.newSingleThreadScheduledExecutor(r->{Thread t=new Thread(r,"feishu-chat-connections");t.setDaemon(true);return t;});
        running=true;scheduler.scheduleWithFixedDelay(this::reconcile,0,5,TimeUnit.SECONDS);
    }
    private synchronized void reconcile(){
        if(!running)return;
        try{
            // Only connection credentials are scanned globally. All conversations run in an explicit tenant.
            List<AiFeishuConfigDO> enabled=TenantUtils.executeIgnore(()->aiFeishuConfigMapper.selectList(new LambdaQueryWrapper<AiFeishuConfigDO>().eq(AiFeishuConfigDO::getChatEnabled,true)));
            Set<Long> seen=new HashSet<>();
            for(AiFeishuConfigDO c:enabled){
                seen.add(c.getId());Holder h=connections.get(c.getId());
                if(h!=null && !same(h.config,c)){remove(c.getId());h=null;}
                if(h==null){h=new Holder(c);connections.put(c.getId(),h);}
                tick(h);
            }
            for(Long id:new ArrayList<>(connections.keySet()))if(!seen.contains(id))remove(id);
        }catch(Exception e){
            // Losing Redis/DB access closes sockets instead of leaving an unowned connection alive.
            for(Long id:new ArrayList<>(connections.keySet()))remove(id);
            log.warn("[FeishuChatRuntime][连接维护失败，将在下一轮重试]");
        }
    }
    private boolean same(AiFeishuConfigDO a,AiFeishuConfigDO b){
        return Objects.equals(a.getAppId(),b.getAppId()) && Objects.equals(a.getAppSecret(),b.getAppSecret()) && Objects.equals(a.getAgentId(),b.getAgentId());
    }
    private String lease(Holder h){return "ai1:feishu-chat:lease:"+h.config.getAppId();}
    private void tick(Holder h){
        Long renewed=stringRedisTemplate.execute(RENEW,Collections.singletonList(lease(h)),h.token);
        if(!Long.valueOf(1).equals(renewed) && !Boolean.TRUE.equals(stringRedisTemplate.opsForValue().setIfAbsent(lease(h),h.token,Duration.ofSeconds(20)))){
            if(h.connection!=null){h.connection.close();h.connection=null;}return;
        }
        if(h.connection!=null){
            h.connection.tick();
            if(!h.connection.canRetry())return;
            if(h.retryAt==0){h.retryAt=System.currentTimeMillis()+Math.min(30000,1000L<<(Math.min(h.failures++,5)));return;}
            if(System.currentTimeMillis()<h.retryAt)return;
            h.connection.close();h.connection=null;
        }
        h.retryAt=0;
        h.connection=new FeishuChatConnection(h.config,messageService,(connection,frame)->smartBridge.receive(connection,frame));
        h.connection.connect();
    }
    public Map<String,Object> status(Long id){
        Holder h=id==null?null:connections.get(id);
        if(h!=null && h.connection!=null)return h.connection.status();
        Map<String,Object> r=new LinkedHashMap<>();r.put("state",h==null?"STOPPED":"WAITING");
        r.put("message",h==null?"未连接":"正在等待连接或由另一服务实例维持连接");r.put("lastUserId","");return r;
    }
    public void refresh(){if(running)scheduler.execute(this::reconcile);}
    public void refresh(Long id){if(running)scheduler.execute(()->{synchronized(this){if(running){remove(id);reconcile();}}});}
    private void remove(Long id){
        Holder h=connections.remove(id);if(h==null)return;
        if(h.connection!=null)h.connection.close();
        try{stringRedisTemplate.execute(RELEASE,Collections.singletonList(lease(h)),h.token);}catch(Exception ignored){}
    }
    @Override public synchronized void stop(){
        running=false;
        if(scheduler!=null){scheduler.shutdownNow();}
        for(Long id:new ArrayList<>(connections.keySet()))remove(id);

    }
    @Override public boolean isRunning(){return running;}
    @Override public boolean isAutoStartup(){return true;}
    @Override public int getPhase(){return 200;}
}
