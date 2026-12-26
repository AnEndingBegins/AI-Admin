package cn.iocoder.yudao.module.ai1.service.feishu;

import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.ai1.dal.dataobject.feishu.AiFeishuConfigDO;
import org.junit.jupiter.api.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class FeishuAutoPushTest {
    private FeishuMessageService service;
    private AiFeishuConfigDO config;
    private JdbcTemplate jdbc;
    @BeforeEach void setup(){
        TenantContextHolder.setTenantId(1L);
        service=spy(new FeishuMessageService());config=new AiFeishuConfigDO();config.setReceiverOpenId("ou_receiver");
        doReturn(config).when(service).getCurrentConfig();
        doNothing().when(service).sendText(anyString(),anyString());
        jdbc=mock(JdbcTemplate.class);ReflectionTestUtils.setField(service,"jdbcTemplate",jdbc);
    }
    @AfterEach void cleanup(){TenantContextHolder.clear();}
    @Test void disabledAutomaticPushNeverSends(){
        config.setAutoPushEnabled(false);service.sendSessionReplyToDefaultUser(11L,"answer");
        verifyNoInteractions(jdbc);verify(service,never()).sendText(anyString(),anyString());
    }
    @Test void missingSwitchDefaultsToOff(){
        service.sendSessionReplyToDefaultUser(11L,"answer");
        verifyNoInteractions(jdbc);verify(service,never()).sendText(anyString(),anyString());
    }
    @Test void enablingAutomaticPushStillDoesNotDuplicateFeishuChatReplies(){
        config.setAutoPushEnabled(true);
        when(jdbc.queryForObject(anyString(),eq(Long.class),eq(1L),eq(11L))).thenReturn(1L);
        service.sendSessionReplyToDefaultUser(11L,"answer");
        verify(service,never()).sendText(anyString(),anyString());
    }
    @Test void enabledPushContinuesForOtherSessions(){
        config.setAutoPushEnabled(true);
        when(jdbc.queryForObject(anyString(),eq(Long.class),eq(1L),eq(11L))).thenReturn(0L);
        service.sendSessionReplyToDefaultUser(11L,"answer");
        verify(service).sendText("ou_receiver","answer");
    }
    @Test void manualTestSendIsAvailableWhileAutomaticPushIsOff(){
        config.setAutoPushEnabled(false);service.sendTextToDefaultUser("manual test");
        verify(service).sendText("ou_receiver","manual test");verifyNoInteractions(jdbc);
    }
}
