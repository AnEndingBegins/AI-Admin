package cn.iocoder.yudao.module.ai1.framework.feishu;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Data
@ConfigurationProperties(prefix = "yudao.ai1.feishu")
public class FeishuProperties {

    /** 飞书自建应用 App ID。 */
    private String appId;

    /** 飞书自建应用 App Secret。 */
    private String appSecret;

    /** 默认接收人的 open_id。 */
    private String receiverOpenId;
}
