package cn.iocoder.yudao.module.ai1.controller.admin.wecom.vo;

import lombok.Data;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Size;

@Data
public class AiWecomConfigSaveReqVO {
    @NotBlank(message = "请输入机器人名称")
    @Size(max = 100, message = "机器人名称不能超过 100 个字符")
    private String robotName;
    @Size(max = 1024, message = "Webhook 地址过长")
    private String webhookUrl;
    @NotNull(message = "请选择是否自动推送 Agent 回复")
    private Boolean replyPushEnabled;
}
