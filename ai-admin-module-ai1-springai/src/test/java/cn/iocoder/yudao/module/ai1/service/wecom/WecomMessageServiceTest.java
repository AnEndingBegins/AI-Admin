package cn.iocoder.yudao.module.ai1.service.wecom;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.module.ai1.controller.admin.wecom.vo.AiWecomConfigSaveReqVO;
import cn.iocoder.yudao.module.ai1.dal.dataobject.wecom.AiWecomConfigDO;
import cn.iocoder.yudao.module.ai1.dal.mysql.wecom.AiWecomConfigMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Collections;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class WecomMessageServiceTest {
    private static final String WEBHOOK = "https://qyapi.weixin.qq.com/cgi-bin/webhook/send?key=test-key";
    private WecomMessageService service;
    private AiWecomConfigMapper mapper;

    @BeforeEach
    void setUp() {
        mapper = mock(AiWecomConfigMapper.class);
        service = spy(new WecomMessageService());
        ReflectionTestUtils.setField(service, "wecomConfigMapper", mapper);
    }

    @Test
    void acceptsOnlyOfficialWebhookWithoutLeakingCredentials() {
        assertDoesNotThrow(() -> service.validateWebhook(WEBHOOK));
        for (String url : new String[] {
                "http://127.0.0.1/?key=private-key",
                "https://qyapi.weixin.qq.com.evil.invalid/cgi-bin/webhook/send?key=private-key",
                "https://user@qyapi.weixin.qq.com/cgi-bin/webhook/send?key=private-key",
                WEBHOOK + "&redirect=http://localhost", WEBHOOK + "#fragment"
        }) {
            ServiceException e = assertThrows(ServiceException.class, () -> service.validateWebhook(url));
            assertFalse(e.getMessage().contains("private-key"));
        }
    }

    @Test
    void blankWebhookPreservesExistingCredentialAndGetDoesNotReturnIt() {
        AiWecomConfigDO config = config(true);
        when(mapper.selectCurrent()).thenReturn(config);
        AiWecomConfigSaveReqVO req = new AiWecomConfigSaveReqVO();
        req.setRobotName("Statistics");
        req.setWebhookUrl("");
        req.setReplyPushEnabled(false);
        service.saveConfig(req);
        ArgumentCaptor<AiWecomConfigDO> captor = ArgumentCaptor.forClass(AiWecomConfigDO.class);
        verify(mapper).updateById(captor.capture());
        assertEquals(WEBHOOK, captor.getValue().getWebhookUrl());
        assertFalse(captor.getValue().getReplyPushEnabled());
        assertTrue(service.getConfig().getWebhookConfigured());
    }

    @Test
    void missingConfigurationCannotEnableReplies() {
        AiWecomConfigSaveReqVO req = new AiWecomConfigSaveReqVO();
        req.setRobotName("Statistics");
        req.setReplyPushEnabled(true);
        assertThrows(ServiceException.class, () -> service.saveConfig(req));
        verify(mapper, never()).insert(any(AiWecomConfigDO.class));
    }

    @Test
    void automaticPushRequiresOptInButManualTestDoesNot() {
        when(mapper.selectCurrent()).thenReturn(config(false));
        doReturn("{\"errcode\":0}").when(service).postMarkdown(anyString(), anyString());
        service.sendReply("A reply");
        verify(service, never()).postMarkdown(anyString(), anyString());
        service.sendTest();
        verify(service).postMarkdown(eq(WEBHOOK), contains("测试消息"));
    }

    @Test
    void unicodeLongMessagesKeepAllContentWithinEachRequestLimit() {
        String text = String.join("", Collections.nCopies(6000, "猴😀")) + "\n| 项目 | 数量 |\n| --- | --- |\n| 实验 | 2 |";
        List<String> parts = WecomMessageService.splitContent(text);
        assertTrue(parts.size() > 1);
        assertEquals(text, String.join("", parts));
        for (String part : parts) {
            assertTrue(part.getBytes(StandardCharsets.UTF_8).length <= 4096);
            assertFalse(Character.isLowSurrogate(part.charAt(0)));
            assertFalse(Character.isHighSurrogate(part.charAt(part.length() - 1)));
        }
    }

    @Test
    void automaticRepliesUseConfiguredWebhookAndPreserveTable() {
        when(mapper.selectCurrent()).thenReturn(config(true));
        doReturn("{\"errcode\":0}").when(service).postMarkdown(anyString(), anyString());
        String text = "| 项目 | 数量 |\n| --- | --- |\n| 实验 | 2 |";
        service.sendReply(text);
        verify(service).postMarkdown(WEBHOOK, "### AI 会话回复\n" + text);
    }

    @Test
    void networkAndRemoteErrorsAreSanitized() {
        when(mapper.selectCurrent()).thenReturn(config(true));
        doThrow(new IllegalStateException(WEBHOOK)).when(service).postMarkdown(anyString(), anyString());
        ServiceException error = assertThrows(ServiceException.class, () -> service.sendReply("result"));
        assertFalse(error.getMessage().contains("test-key"));
        assertNull(error.getCause());
        doReturn("{\"errcode\":93000,\"errmsg\":\"test-key\"}").when(service).postMarkdown(anyString(), anyString());
        error = assertThrows(ServiceException.class, () -> service.sendReply("result"));
        assertTrue(error.getMessage().contains("93000"));
        assertFalse(error.getMessage().contains("test-key"));
    }

    private AiWecomConfigDO config(boolean enabled) {
        AiWecomConfigDO config = new AiWecomConfigDO();
        config.setId(1L);
        config.setRobotName("Statistics");
        config.setWebhookUrl(WEBHOOK);
        config.setReplyPushEnabled(enabled);
        return config;
    }
}
