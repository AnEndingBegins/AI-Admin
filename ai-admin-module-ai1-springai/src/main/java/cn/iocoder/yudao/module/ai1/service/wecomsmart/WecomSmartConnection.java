package cn.iocoder.yudao.module.ai1.service.wecomsmart;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import cn.iocoder.yudao.module.ai1.dal.dataobject.wecomsmart.AiWecomSmartConfigDO;
import okhttp3.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BiConsumer;

/** An authenticated WeCom connection. Frames and credentials must never be logged. */
public class WecomSmartConnection extends WebSocketListener {
    public static final String ENDPOINT="wss://openws.work.weixin.qq.com";
    private final AiWecomSmartConfigDO config;
    private final OkHttpClient client;
    private final BiConsumer<WecomSmartConnection,JSONObject> receiver;
    private final ConcurrentMap<String,Pending> pending=new ConcurrentHashMap<>();
    private volatile WebSocket socket;
    private volatile boolean active=true;
    private volatile boolean retryable=true;
    private volatile String state="CONNECTING";
    private volatile String error="";
    private volatile String lastUserId="";
    private volatile long openedAt=System.currentTimeMillis(), lastPong=openedAt, lastPing=0;
    private final String authId="aibot_subscribe_"+UUID.randomUUID();
    private static class Pending {
        final long time=System.currentTimeMillis();
        final CompletableFuture<Void> future=new CompletableFuture<>();
    }
    public WecomSmartConnection(AiWecomSmartConfigDO config,OkHttpClient client,
                               BiConsumer<WecomSmartConnection,JSONObject> receiver) {
        this.config=config;this.client=client;this.receiver=receiver;
    }
    public void connect(){socket=client.newWebSocket(new Request.Builder().url(ENDPOINT).build(),this);}
    public AiWecomSmartConfigDO getConfig(){return config;}
    public boolean isConnected(){return active && "CONNECTED".equals(state);}
    public boolean canRetry(){return active && retryable && "RECONNECTING".equals(state);}
    public Map<String,Object> status(){
        Map<String,Object> r=new LinkedHashMap<>();r.put("state",state);r.put("message",error);r.put("lastUserId",lastUserId);return r;
    }
    @Override public void onOpen(WebSocket ws,Response response){
        if(!active){ws.cancel();return;} socket=ws;state="AUTHENTICATING";openedAt=System.currentTimeMillis();
        send("aibot_subscribe",authId,JSONUtil.createObj().set("bot_id",config.getBotId()).set("secret",config.getSecret()));
    }
    static JSONObject frame(String cmd,String reqId,JSONObject body){
        JSONObject r=JSONUtil.createObj().set("cmd",cmd).set("headers",JSONUtil.createObj().set("req_id",reqId));
        if(body!=null)r.set("body",body);return r;
    }
    private boolean send(String cmd,String reqId,JSONObject body){
        WebSocket ws=socket;return active && ws!=null && ws.send(frame(cmd,reqId,body).toString());
    }
    @Override public void onMessage(WebSocket ws,String text){
        if(!active)return;
        try{handle(JSONUtil.parseObj(text));}catch(Exception ignored){error="收到无法处理的协议消息";}
    }
    void handle(JSONObject f){
        JSONObject headers=f.getJSONObject("headers");String req=headers==null?"":headers.getStr("req_id","");
        String cmd=f.getStr("cmd","");
        if(authId.equals(req)){
            Integer code=f.getInt("errcode");
            if(code!=null && code==0){state="CONNECTED";error="";lastPong=System.currentTimeMillis();}
            else {retryable=false;state="AUTH_FAILED";error="认证失败（错误码 "+code+"），请检查 Bot ID 和 Secret 后重新连接";cancelSocket();}
            return;
        }
        if(req.startsWith("ping_")){
            if(Integer.valueOf(0).equals(f.getInt("errcode")))lastPong=System.currentTimeMillis();return;
        }
        JSONObject body=f.getJSONObject("body");
        if("aibot_event_callback".equals(cmd) && body!=null){
            JSONObject event=body.getJSONObject("event");String type=event==null?"":event.getStr("eventtype","");
            if("disconnected_event".equals(type)){
                retryable=false;state="CONFLICT";error="机器人被其他连接接管，请停止其他服务后手动重新连接";cancelSocket();
            }else if("enter_chat".equals(type) && isConnected()){
                send("aibot_respond_welcome_msg",req,JSONUtil.createObj().set("msgtype","text").set("text",JSONUtil.createObj().set("content","你好，请发送文字问题；首次使用请联系管理员绑定项目账号。")));
            }
            return;
        }
        if("aibot_msg_callback".equals(cmd) && body!=null && isConnected() && !req.isEmpty()){
            JSONObject from=body.getJSONObject("from");lastUserId=from==null?"":from.getStr("userid","");
            receiver.accept(this,f);return;
        }
        Pending ack=pending.remove(req);
        if(ack!=null){
            Integer code=f.getInt("errcode");
            if(Integer.valueOf(0).equals(code))ack.future.complete(null);
            else ack.future.completeExceptionally(new IllegalStateException("企业微信回复失败（错误码 "+code+"）"));
        }
    }
    public CompletableFuture<Void> reply(String reqId,String streamId,String content,boolean finish){
        Pending ack=new Pending();
        if(!isConnected() || pending.putIfAbsent(reqId,ack)!=null){
            ack.future.completeExceptionally(new IllegalStateException("连接不可用或上次回复仍在等待确认"));return ack.future;
        }
        JSONObject body=JSONUtil.createObj().set("msgtype","stream").set("stream",JSONUtil.createObj().set("id",streamId).set("content",content).set("finish",finish));
        if(!send("aibot_respond_msg",reqId,body)){
            pending.remove(reqId,ack);ack.future.completeExceptionally(new IllegalStateException("连接不可用"));
        }
        return ack.future;
    }
    public void tick(){
        long now=System.currentTimeMillis();
        pending.forEach((id,p)->{if(now-p.time>10000 && pending.remove(id,p))p.future.completeExceptionally(new IllegalStateException("企业微信消息回执超时"));});
        if(!active)return;
        if(("CONNECTING".equals(state) || "AUTHENTICATING".equals(state)) && now-openedAt>20000){fail();return;}
        if(!isConnected())return;
        if(now-lastPong>90000){fail();return;}
        if(now-lastPing>30000){lastPing=now;if(!send("ping","ping_"+UUID.randomUUID(),null))fail();}
    }
    @Override public void onFailure(WebSocket ws,Throwable t,Response response){fail();}
    @Override public void onClosing(WebSocket ws,int code,String reason){ws.close(code,"");fail();}
    @Override public void onClosed(WebSocket ws,int code,String reason){fail();}
    private void fail(){
        if(!active || !retryable)return;
        state="RECONNECTING";error="连接中断，正在自动重连";cancelSocket();
    }
    private void cancelSocket(){
        WebSocket ws=socket;socket=null;if(ws!=null)ws.cancel();
        pending.forEach((id,p)->p.future.completeExceptionally(new IllegalStateException("连接已断开")));pending.clear();
    }
    public void close(){active=false;retryable=false;state="STOPPED";cancelSocket();}
}
