package cn.iocoder.yudao.module.ai1.service.feishu;
import cn.hutool.json.*;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.framework.tenant.core.service.TenantFrameworkService;
import cn.iocoder.yudao.module.ai1.dal.dataobject.feishu.AiFeishuConfigDO;
import cn.iocoder.yudao.module.ai1.dal.dataobject.session.*;
import cn.iocoder.yudao.module.ai1.service.session.*;
import cn.iocoder.yudao.module.ai1.util.AiSessionUtils;
import cn.iocoder.yudao.module.system.dal.dataobject.user.AdminUserDO;
import org.junit.jupiter.api.*;
import org.redisson.api.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.*;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
class FeishuChatBridgeTest {
    private FeishuChatBridge bridge;
    private FeishuChatConnection connection;
    private AiFeishuConfigDO config;
    private AiSessionService sessions;
    private AiSessionMessageService messages;
    private JdbcTemplate jdbc;
    private TenantFrameworkService tenants;
    private RedissonClient redis;
    private AdminUserDO user;
    private JSONObject body;
    @BeforeEach void setup(){
        bridge=spy(new FeishuChatBridge());connection=mock(FeishuChatConnection.class);
        config=new AiFeishuConfigDO();config.setId(1L);config.setTenantId(1L);config.setAppId("test");config.setAgentId(10L);
        when(connection.getConfig()).thenReturn(config);when(connection.isActive()).thenReturn(true);when(connection.reply(anyString(),anyString(),anyString(),anyBoolean())).thenReturn(CompletableFuture.completedFuture(null));
        tenants=mock(TenantFrameworkService.class);ReflectionTestUtils.setField(bridge,"tenantFrameworkService",tenants);
        ReflectionTestUtils.setField(bridge,"agentService",mock(cn.iocoder.yudao.module.ai1.service.agent.AiAgentService.class));
        sessions=mock(AiSessionService.class);messages=mock(AiSessionMessageService.class);jdbc=mock(JdbcTemplate.class);redis=mock(RedissonClient.class);
        ReflectionTestUtils.setField(bridge,"sessionService",sessions);ReflectionTestUtils.setField(bridge,"sessionMessageService",messages);ReflectionTestUtils.setField(bridge,"jdbcTemplate",jdbc);ReflectionTestUtils.setField(bridge,"redissonClient",redis);
        user=new AdminUserDO();user.setId(7L);user.setTenantId(1L);user.setStatus(0);user.setNickname("test");
        body=JSONUtil.createObj().set("msgtype","text").set("chattype","single").set("text",JSONUtil.createObj().set("content","统计实验分配"));
        TenantContextHolder.setTenantId(1L);
    }
    @AfterEach void cleanup(){bridge.shutdown();TenantContextHolder.clear();SecurityContextHolder.clearContext();}
    @Test void unboundSendersNeverInvokeAgent(){
        doReturn(null).when(bridge).resolveUser(1L,"test","alice");bridge.process(connection,"r","s","alice",body);
        verifyNoInteractions(sessions,messages);verify(connection).reply(eq("r"),eq("s"),contains("绑定"),eq(true));
    }
    @Test void differentMembersChatsAndAccountsNeverShareContext(){
        String key=FeishuChatBridge.conversationKey(config,body,"alice",7L);
        assertNotEquals(key,FeishuChatBridge.conversationKey(config,body,"bob",7L));
        assertNotEquals(key,FeishuChatBridge.conversationKey(config,body,"alice",8L));
        assertNotEquals(key,FeishuChatBridge.conversationKey(config,JSONUtil.createObj().set("chattype","group").set("chatid","group1"),"alice",7L));
        config.setTenantId(2L);assertNotEquals(key,FeishuChatBridge.conversationKey(config,body,"alice",7L));
        config.setTenantId(1L);config.setAppId("other-app");assertNotEquals(key,FeishuChatBridge.conversationKey(config,body,"alice",7L));
        config.setAppId("test");config.setAgentId(11L);assertNotEquals(key,FeishuChatBridge.conversationKey(config,body,"alice",7L));
    }
    private void mockRound(){
        doReturn(user).when(bridge).resolveUser(1L,"test","alice");RLock lock=mock(RLock.class);when(redis.getLock(anyString())).thenReturn(lock);when(lock.tryLock()).thenReturn(true);when(lock.isHeldByCurrentThread()).thenReturn(true);
        String key=FeishuChatBridge.conversationKey(config,body,"alice",7L);
        when(jdbc.queryForList(anyString(),eq(Long.class),eq(1L),eq(key))).thenReturn(Collections.singletonList(100L));
        when(sessions.validateSessionMy(7L,100L)).thenReturn(new AiSessionDO());
        when(messages.submitSessionMessage(eq(7L),any())).thenAnswer(i->{assertEquals(7L,SecurityFrameworkUtils.getLoginUserId());assertEquals(1L,TenantContextHolder.getTenantId());return 42L;});
        AiSessionMessageDO m=new AiSessionMessageDO();m.setStatus(1);m.setParts(AiSessionUtils.buildTextParts("统计结果"));when(messages.getSessionMessage(42L)).thenReturn(m);
    }
    @Test void mappedUserUsesExistingSessionQueueAndRestoresSecurityContext(){
        mockRound();SecurityContext original=SecurityContextHolder.getContext();bridge.process(connection,"r","s","alice",body);
        verify(messages).submitSessionMessage(eq(7L),argThat(r->r.getSessionId().equals(100L)));
        verify(connection).reply("r","s","统计结果",true);assertSame(original,SecurityContextHolder.getContext());
    }
    @Test void revokingBindingDuringGenerationSuppressesResult(){
        mockRound();doReturn(user,(Object)null).when(bridge).resolveUser(1L,"test","alice");bridge.process(connection,"r","s","alice",body);
        verify(connection,never()).reply("r","s","统计结果",true);verify(connection).reply(eq("r"),eq("s"),contains("绑定已变更"),eq(true));
    }
    @Test void disabledTenantsNeverInvokeAgent(){
        doThrow(new IllegalStateException("disabled tenant")).when(tenants).validTenant(1L);
        bridge.process(connection,"r","s","alice",body);verifyNoInteractions(sessions,messages);
    }
    @Test void unsupportedMessagesNeverInvokeAgent(){
        body.set("msgtype","image");bridge.process(connection,"r","s","alice",body);verifyNoInteractions(sessions,messages);
    }
    @Test void reasoningAndToolsNeverAppearInReply(){
        mockRound();AiSessionMessageDO m=messages.getSessionMessage(42L);
        AiSessionMessageDO.Part reasoning=new AiSessionMessageDO.Part();reasoning.setType("reasoning");reasoning.setText("private reasoning");
        AiSessionMessageDO.Part tool=new AiSessionMessageDO.Part();tool.setType("tool");tool.setText("private tool arguments");
        List<AiSessionMessageDO.Part> parts=new ArrayList<>();parts.add(reasoning);parts.addAll(m.getParts());parts.add(tool);m.setParts(parts);
        bridge.process(connection,"r","s","alice",body);
        verify(connection).reply("r","s","统计结果",true);
        verify(connection,never()).reply(anyString(),anyString(),contains("private"),anyBoolean());
    }
    @Test void clearOnlyResetsThisConversationAndDoesNotGenerate(){
        mockRound();body.getJSONObject("text").set("content","/clear");bridge.process(connection,"r","s","alice",body);
        verify(jdbc).update(contains("DELETE FROM ai1_feishu_chat_session"),eq(1L),eq(FeishuChatBridge.conversationKey(config,body,"alice",7L)));
        verify(messages,never()).submitSessionMessage(anyLong(),any());
    }
    @Test void duplicateDeliveryDoesNotRunAgentOrSendAnotherAcknowledgement(){
        org.springframework.data.redis.core.StringRedisTemplate template=mock(org.springframework.data.redis.core.StringRedisTemplate.class);
        org.springframework.data.redis.core.ValueOperations<String,String> values=mock(org.springframework.data.redis.core.ValueOperations.class);
        when(template.opsForValue()).thenReturn(values);when(values.setIfAbsent(anyString(),anyString(),any(java.time.Duration.class))).thenReturn(false);
        ReflectionTestUtils.setField(bridge,"stringRedisTemplate",template);
        JSONObject frame=JSONUtil.createObj().set("headers",JSONUtil.createObj().set("req_id","om_1"))
                .set("body",body.set("msgid","om_1").set("from",JSONUtil.createObj().set("userid","alice")));
        bridge.receive(connection,frame);verifyNoInteractions(messages,sessions);verify(connection,never()).reply(anyString(),anyString(),anyString(),anyBoolean());
    }
    @Test void overloadedDispatchAllowsPlatformRetryInsteadOfLosingMessage(){
        org.springframework.data.redis.core.StringRedisTemplate template=mock(org.springframework.data.redis.core.StringRedisTemplate.class);
        org.springframework.data.redis.core.ValueOperations<String,String> values=mock(org.springframework.data.redis.core.ValueOperations.class);
        when(template.opsForValue()).thenReturn(values);when(values.setIfAbsent(anyString(),anyString(),any(java.time.Duration.class))).thenReturn(true);
        ReflectionTestUtils.setField(bridge,"stringRedisTemplate",template);bridge.shutdown();
        JSONObject frame=JSONUtil.createObj().set("headers",JSONUtil.createObj().set("req_id","om_1"))
                .set("body",body.set("msgid","om_1").set("from",JSONUtil.createObj().set("userid","alice")));
        assertThrows(RejectedExecutionException.class,()->bridge.receive(connection,frame));verify(template).delete(anyString());verifyNoInteractions(messages,sessions);
    }
}
