package cn.iocoder.yudao.module.ai1.service.wecomsmart;
import cn.hutool.json.*;
import cn.iocoder.yudao.module.ai1.dal.dataobject.wecomsmart.AiWecomSmartConfigDO;
import okhttp3.*;
import org.junit.jupiter.api.*;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BiConsumer;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
class WecomSmartConnectionTest {
    private WebSocket socket;
    private WecomSmartConnection connection;
    private List<JSONObject> sent;
    private BiConsumer<WecomSmartConnection,JSONObject> receiver;
    @BeforeEach void setup(){
        socket=mock(WebSocket.class);sent=new ArrayList<>();receiver=mock(BiConsumer.class);
        AiWecomSmartConfigDO c=new AiWecomSmartConfigDO();c.setBotId("test-bot");c.setSecret("private-test-secret");
        connection=new WecomSmartConnection(c,new OkHttpClient(),receiver);
        when(socket.send(anyString())).thenAnswer(i->{sent.add(JSONUtil.parseObj(i.getArgument(0,String.class)));return true;});
        connection.onOpen(socket,new Response.Builder().request(new Request.Builder().url("https://example.invalid").build()).protocol(Protocol.HTTP_1_1).code(101).message("test").build());
    }
    private void authenticate(){connection.handle(JSONUtil.createObj().set("headers",sent.get(0).getJSONObject("headers")).set("errcode",0));}
    @AfterEach void stop(){connection.close();}
    @Test void authenticationRequiresAckAndStatusNeverContainsSecret(){
        assertEquals("aibot_subscribe",sent.get(0).getStr("cmd"));
        assertEquals("test-bot",sent.get(0).getJSONObject("body").getStr("bot_id"));
        assertFalse(connection.isConnected());authenticate();assertTrue(connection.isConnected());
        assertFalse(JSONUtil.toJsonStr(connection.status()).contains("private-test-secret"));
    }
    @Test void invalidCredentialsStopReconnectAndHideProviderError(){
        connection.handle(JSONUtil.createObj().set("headers",sent.get(0).getJSONObject("headers")).set("errcode",40001).set("errmsg","private-test-secret"));
        assertEquals("AUTH_FAILED",connection.status().get("state"));assertFalse(connection.canRetry());
        assertFalse(JSONUtil.toJsonStr(connection.status()).contains("private-test-secret"));
    }
    @Test void replyUsesOriginalRequestIdAndStableStreamIdAndWaitsForAck(){
        authenticate();CompletableFuture<Void> f=connection.reply("incoming-123","stream-456","| 项目 | 数量 |",true);
        JSONObject frame=sent.get(1);assertEquals("aibot_respond_msg",frame.getStr("cmd"));
        assertEquals("incoming-123",frame.getJSONObject("headers").getStr("req_id"));
        assertEquals("stream-456",frame.getJSONObject("body").getJSONObject("stream").getStr("id"));assertFalse(f.isDone());
        connection.handle(JSONUtil.createObj().set("headers",frame.getJSONObject("headers")).set("errcode",0));assertTrue(f.isDone());assertFalse(f.isCompletedExceptionally());
    }
    @Test void onlyAuthenticatedCallbacksAreDispatched(){
        JSONObject msg=WecomSmartConnection.frame("aibot_msg_callback","m1",JSONUtil.createObj().set("from",JSONUtil.createObj().set("userid","alice")));
        connection.handle(msg);verifyNoInteractions(receiver);authenticate();connection.handle(msg);verify(receiver).accept(connection,msg);
        assertEquals("alice",connection.status().get("lastUserId"));
    }
    @Test void takeoverStopsReconnectRatherThanFightingAnotherClient(){
        authenticate();connection.handle(WecomSmartConnection.frame("aibot_event_callback","event",JSONUtil.createObj().set("event",JSONUtil.createObj().set("eventtype","disconnected_event"))));
        assertEquals("CONFLICT",connection.status().get("state"));assertFalse(connection.canRetry());
    }
    @Test void missedHeartbeatClosesConnectionAndAllowsRetry(){
        authenticate();ReflectionTestUtils.setField(connection,"lastPong",0L);connection.tick();assertTrue(connection.canRetry());verify(socket).cancel();
    }
}
