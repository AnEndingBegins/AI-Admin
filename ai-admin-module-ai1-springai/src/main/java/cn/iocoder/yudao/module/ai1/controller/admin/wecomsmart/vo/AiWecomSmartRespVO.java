package cn.iocoder.yudao.module.ai1.controller.admin.wecomsmart.vo;
import lombok.Data;
@Data
public class AiWecomSmartRespVO {
    private String name;
    private String botId;
    private Long agentId;
    private Boolean secretConfigured;
    private Boolean enabled;
}
