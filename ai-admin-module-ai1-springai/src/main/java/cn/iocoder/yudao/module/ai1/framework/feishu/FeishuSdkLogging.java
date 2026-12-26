package cn.iocoder.yudao.module.ai1.framework.feishu;
import org.springframework.context.annotation.Configuration;
import javax.annotation.PostConstruct;
/** The SDK includes authenticated connection URLs and event payloads in its own logs. */
@Configuration
public class FeishuSdkLogging {
    @PostConstruct public void configure() {
        org.slf4j.Logger logger=org.slf4j.LoggerFactory.getLogger("com.lark.oapi.ws");
        if(logger instanceof ch.qos.logback.classic.Logger)
            ((ch.qos.logback.classic.Logger)logger).setLevel(ch.qos.logback.classic.Level.OFF);
    }
}
