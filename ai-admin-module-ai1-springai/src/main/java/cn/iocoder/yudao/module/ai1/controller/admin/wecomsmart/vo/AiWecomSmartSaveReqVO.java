package cn.iocoder.yudao.module.ai1.controller.admin.wecomsmart.vo;
import lombok.Data;
import javax.validation.constraints.*;
@Data
public class AiWecomSmartSaveReqVO {
    @NotBlank @Size(max=100) private String name;
    @NotBlank @Pattern(regexp="[A-Za-z0-9_-]{1,128}", message="Bot ID 格式不正确") private String botId;
    @Size(max=1024) private String secret;
    @NotNull private Long agentId;
    @NotNull private Boolean enabled;
}
