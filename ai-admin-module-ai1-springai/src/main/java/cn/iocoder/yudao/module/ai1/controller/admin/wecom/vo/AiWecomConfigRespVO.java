package cn.iocoder.yudao.module.ai1.controller.admin.wecom.vo;

import lombok.Data;

@Data
public class AiWecomConfigRespVO {
    private String robotName;
    private Boolean webhookConfigured;
    private Boolean replyPushEnabled;
}
