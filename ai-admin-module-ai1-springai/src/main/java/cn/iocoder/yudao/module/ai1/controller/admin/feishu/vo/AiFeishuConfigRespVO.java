package cn.iocoder.yudao.module.ai1.controller.admin.feishu.vo;

import lombok.Data;

@Data
public class AiFeishuConfigRespVO {

    private String appId;
    private String receiverOpenId;
    private Boolean autoPushEnabled;
    private Boolean appSecretConfigured;
}
