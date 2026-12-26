package cn.iocoder.yudao.module.ai1.controller.admin.wecomsmart.vo;
import lombok.Data;
import javax.validation.constraints.*;
@Data
public class AiWecomSmartBindingReqVO {
    @NotBlank @Size(max=128) private String wecomUserId;
    @NotNull private Long userId;
}
