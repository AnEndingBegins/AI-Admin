package cn.iocoder.yudao.module.ai1.controller.admin.feishu.vo;
import lombok.Data;
import javax.validation.constraints.NotNull;
@Data
public class AiFeishuChatSaveReqVO {
    @NotNull private Long agentId;
    @NotNull private Boolean enabled;
}
