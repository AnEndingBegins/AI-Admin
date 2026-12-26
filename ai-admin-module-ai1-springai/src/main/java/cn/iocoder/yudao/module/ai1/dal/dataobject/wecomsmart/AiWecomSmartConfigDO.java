package cn.iocoder.yudao.module.ai1.dal.dataobject.wecomsmart;

import cn.iocoder.yudao.framework.mybatis.core.type.EncryptTypeHandler;
import cn.iocoder.yudao.framework.tenant.core.db.TenantBaseDO;
import com.baomidou.mybatisplus.annotation.*;
import lombok.*;

@Data
@EqualsAndHashCode(callSuper = true)
@ToString(exclude = "secret")
@TableName(value = "ai1_wecom_smart_config", autoResultMap = true)
public class AiWecomSmartConfigDO extends TenantBaseDO {
    @TableId private Long id;
    private String name;
    private String botId;
    @TableField(typeHandler = EncryptTypeHandler.class)
    private String secret;
    private Long agentId;
    private Boolean enabled;
}
