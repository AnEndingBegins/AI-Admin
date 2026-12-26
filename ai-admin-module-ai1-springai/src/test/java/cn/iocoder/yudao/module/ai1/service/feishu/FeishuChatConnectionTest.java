package cn.iocoder.yudao.module.ai1.service.feishu;

import cn.hutool.json.*;
import cn.iocoder.yudao.module.ai1.dal.dataobject.feishu.AiFeishuConfigDO;
import com.lark.oapi.ws.Client;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class FeishuChatConnectionTest {
    JSONObject event(String chatType,String senderType,String text){
        return JSONUtil.createObj().set("event",JSONUtil.createObj()
                .set("sender",JSONUtil.createObj().set("sender_type",senderType).set("sender_id",JSONUtil.createObj().set("open_id","ou_alice")))
                .set("message",JSONUtil.createObj().set("message_id","om_123").set("chat_id","oc_123")
                        .set("chat_type",chatType).set("message_type","text")
                        .set("content",JSONUtil.createObj().set("text",text).toString())));
    }
    JSONObject mention(String key,String id){return JSONUtil.createObj().set("key",key).set("id",JSONUtil.createObj().set("open_id",id));}
    @Test void directHumanTextIsAccepted(){
        JSONObject normalized=FeishuChatConnection.normalize(event("p2p","user","查询猴只数量"),"ou_bot");
        assertEquals("查询猴只数量",normalized.getJSONObject("text").getStr("content"));
        assertEquals("om_123",normalized.getStr("msgid"));
        assertEquals("ou_alice",normalized.getJSONObject("from").getStr("userid"));
    }
    @Test void groupMustMentionThisBotAndOnlyItsPlaceholderIsRemoved(){
        JSONObject e=event("group","user","@_user_1 查询 @_user_2 的记录");
        assertNull(FeishuChatConnection.normalize(e,"ou_bot"));
        e.getJSONObject("event").getJSONObject("message").set("mentions",new JSONArray().put(mention("@_user_2","ou_other")));
        assertNull(FeishuChatConnection.normalize(e,"ou_bot"));
        e.getJSONObject("event").getJSONObject("message").getJSONArray("mentions").put(mention("@_user_1","ou_bot"));
        assertEquals("查询 @_user_2 的记录",FeishuChatConnection.normalize(e,"ou_bot").getJSONObject("text").getStr("content"));
    }
    @Test void botMessagesAndMalformedEventsNeverEnterAgent(){
        assertNull(FeishuChatConnection.normalize(event("p2p","app","loop"),"ou_bot"));
        assertNull(FeishuChatConnection.normalize(new JSONObject(),"ou_bot"));
        JSONObject e=event("p2p","user","question");e.getJSONObject("event").getJSONObject("message").set("content","{bad json");
        assertNull(FeishuChatConnection.normalize(e,"ou_bot"));
    }
    @Test void missingIdentityAndUnknownChatsAreRejected(){
        JSONObject e=event("unknown","user","question");assertNull(FeishuChatConnection.normalize(e,"ou_bot"));
        e=event("p2p","user","question");e.getJSONObject("event").getJSONObject("sender").remove("sender_id");
        assertNull(FeishuChatConnection.normalize(e,"ou_bot"));
    }
    @Test void pinnedSdkCanReleaseItsExecutorOnClose() throws Exception {
        Client sdk=new Client.Builder("test","test").build();
        FeishuChatConnection connection=new FeishuChatConnection(new AiFeishuConfigDO(),mock(FeishuMessageService.class),(c,e)->{});
        ReflectionTestUtils.setField(connection,"client",sdk);
        ExecutorService executor=(ExecutorService)ReflectionTestUtils.getField(sdk,"executor");
        connection.close();
        assertTrue(executor.isShutdown());assertFalse(connection.isActive());assertEquals("STOPPED",connection.status().get("state"));
    }
    @Test void disabledConnectionCannotSendAnything(){
        FeishuMessageService sender=mock(FeishuMessageService.class);
        FeishuChatConnection c=new FeishuChatConnection(new AiFeishuConfigDO(),sender,(x,e)->{});c.close();
        assertTrue(c.reply("om_1","","private answer",true).isCompletedExceptionally());verifyNoInteractions(sender);
    }
}
