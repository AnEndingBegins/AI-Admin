package cn.iocoder.yudao.module.ai1.service.feishu;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.*;
import cn.iocoder.yudao.module.ai1.dal.dataobject.feishu.AiFeishuConfigDO;
import com.lark.oapi.core.utils.Jsons;
import com.lark.oapi.event.EventDispatcher;
import com.lark.oapi.service.im.ImService;
import com.lark.oapi.service.im.v1.model.P2MessageReceiveV1;
import com.lark.oapi.ws.Client;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BiConsumer;

/** Official SDK transport. Events, credentials and WebSocket URLs must never be logged. */
public class FeishuChatConnection {
    private final AiFeishuConfigDO config;
    private final FeishuMessageService messages;
    private final BiConsumer<FeishuChatConnection,JSONObject> receiver;
    private final ExecutorService io=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"feishu-chat-connect");t.setDaemon(true);return t;});
    private final com.lark.oapi.okhttp.OkHttpClient http=new com.lark.oapi.okhttp.OkHttpClient.Builder()
            .connectTimeout(10,TimeUnit.SECONDS).readTimeout(10,TimeUnit.SECONDS).build();
    private volatile Client client;
    private volatile boolean active=true;
    private volatile String state="CONNECTING", error="", lastUserId="", botOpenId="";

    public FeishuChatConnection(AiFeishuConfigDO config,FeishuMessageService messages,
                                BiConsumer<FeishuChatConnection,JSONObject> receiver){
        this.config=config;this.messages=messages;this.receiver=receiver;
    }
    public AiFeishuConfigDO getConfig(){return config;}
    public boolean isActive(){return active;}
    public boolean isConnected(){return active && "CONNECTED".equals(state);}
    public boolean canRetry(){return active && "FAILED".equals(state);}
    public void tick(){}
    public Map<String,Object> status(){
        Map<String,Object> r=new LinkedHashMap<>();r.put("state",state);r.put("message",error);r.put("lastUserId",lastUserId);return r;
    }
    public void connect(){
        io.execute(()->{
            try{
                botOpenId=messages.botOpenId(config);
                EventDispatcher handler=EventDispatcher.newBuilder("","")
                        .onP2MessageReceiveV1(new ImService.P2MessageReceiveV1Handler(){
                            @Override public void handle(P2MessageReceiveV1 event){
                                handleEvent(JSONUtil.parseObj(Jsons.DEFAULT.toJson(event)));
                            }
                        }).build();
                synchronized(this){
                    if(!active)return;
                    client=new Client.Builder(config.getAppId(),config.getAppSecret())
                            .eventHandler(handler).httpClient(http)
                            .tenantAccessTokenProvider(()->{
                                if(!active)throw new IllegalStateException("连接已关闭");
                                String token=messages.accessToken(config);
                                if(!active)throw new IllegalStateException("连接已关闭");
                                return token;
                            })
                            .onReconnecting(()->{if(active)state="RECONNECTING";})
                            .onReconnected(()->{if(active){state="CONNECTED";error="";}}).build();
                }
                client.start();client.awaitReady(15000);
                if(active){state="CONNECTED";error="";}
            }catch(Exception e){
                if(active){state="FAILED";error="连接未完成，请检查应用凭证、机器人能力、长连接订阅设置和网络，系统将重试。";}
            }
        });
    }

    void handleEvent(JSONObject envelope){
        if(!active)return;
        JSONObject body=normalize(envelope,botOpenId);
        if(body==null)return;
        lastUserId=body.getJSONObject("from").getStr("userid");
        receiver.accept(this,JSONUtil.createObj().set("headers",JSONUtil.createObj().set("req_id",body.getStr("msgid"))).set("body",body));
    }

    /** Only human text in a direct chat or an explicit mention of this bot reaches the bridge. */
    static JSONObject normalize(JSONObject envelope,String botOpenId){
        JSONObject event=envelope.getJSONObject("event");if(event==null)return null;
        JSONObject sender=event.getJSONObject("sender"), message=event.getJSONObject("message");
        if(sender==null || message==null || !"user".equals(sender.getStr("sender_type")))return null;
        JSONObject senderId=sender.getJSONObject("sender_id");
        String openId=senderId==null?null:senderId.getStr("open_id");
        String messageId=message.getStr("message_id"), chatId=message.getStr("chat_id"), chatType=message.getStr("chat_type");
        if(StrUtil.hasBlank(openId,messageId,chatId) || !("p2p".equals(chatType) || "group".equals(chatType)))return null;
        JSONArray mentions=message.getJSONArray("mentions");boolean addressed=false;
        Set<String> selfKeys=new HashSet<>();
        if(mentions!=null)for(int i=0;i<mentions.size();i++){
            JSONObject mention=mentions.getJSONObject(i), id=mention.getJSONObject("id");
            if(id!=null && StrUtil.isNotBlank(botOpenId) && botOpenId.equals(id.getStr("open_id"))){
                addressed=true;String key=mention.getStr("key");if(StrUtil.isNotBlank(key))selfKeys.add(key);
            }
        }
        if("group".equals(chatType) && !addressed)return null;
        String type=message.getStr("message_type"), content="";
        if("text".equals(type)){
            try{content=JSONUtil.parseObj(message.getStr("content","{}")).getStr("text","");}catch(Exception ignored){return null;}
            for(String key:selfKeys)content=content.replace(key,"");
        }
        return JSONUtil.createObj().set("msgid",messageId).set("chattype",chatType).set("chatid",chatId)
                .set("from",JSONUtil.createObj().set("userid",openId)).set("msgtype",type)
                .set("text",JSONUtil.createObj().set("content",content.trim()));
    }

    public CompletableFuture<Void> reply(String messageId,String streamId,String text,boolean finish){
        try{
            if(!active)throw new IllegalStateException("飞书连接已停用");
            messages.reply(config,messageId,text);
            return CompletableFuture.completedFuture(null);
        }catch(Exception e){CompletableFuture<Void> r=new CompletableFuture<>();r.completeExceptionally(e);return r;}
    }
    public synchronized void close(){
        active=false;state="STOPPED";
        if(client!=null){
            client.close();
            // SDK 2.11.0 close() stops reconnect but leaves its protected executor alive.
            // Release it explicitly; the pinned-SDK lifecycle test guards this compatibility shim.
            try{
                java.lang.reflect.Field field=Client.class.getDeclaredField("executor");field.setAccessible(true);
                ((ExecutorService)field.get(client)).shutdownNow();
            }catch(ReflectiveOperationException e){throw new IllegalStateException("无法释放飞书 SDK 线程",e);}
        }
        io.shutdownNow();http.dispatcher().cancelAll();http.dispatcher().executorService().shutdownNow();http.connectionPool().evictAll();
    }
}
