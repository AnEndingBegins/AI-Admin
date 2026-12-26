package cn.iocoder.yudao.module.ai1.controller.admin.feishu.vo;
import lombok.Data;
import javax.validation.constraints.*;
@Data
public class AiFeishuBindingReqVO {
    @NotBlank @Size(max=128) @Pattern(regexp="ou_[A-Za-z0-9_-]+") private String openId;
    @NotNull private Long userId;
}
