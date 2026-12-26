package cn.iocoder.yudao.module.ai1.controller.admin.feishu.vo;

import lombok.Data;

import javax.validation.constraints.NotBlank;

@Data
public class AiFeishuConfigSaveReqVO {

    @NotBlank(message = "App ID 不能为空")
    private String appId;
    /** 留空表示保留数据库中的现有密钥。 */
    private String appSecret;
    @NotBlank(message = "接收人的 open_id 不能为空")
    private String receiverOpenId;
}
