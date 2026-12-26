package cn.iocoder.yudao.module.ai1.dal.dataobject.wecom;

import cn.iocoder.yudao.framework.mybatis.core.type.EncryptTypeHandler;
import cn.iocoder.yudao.framework.tenant.core.db.TenantBaseDO;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

@TableName(value = "ai1_wecom_config", autoResultMap = true)
@Data
@EqualsAndHashCode(callSuper = true)
public class AiWecomConfigDO extends TenantBaseDO {
    @TableId
    private Long id;
    private String robotName;
    @TableField(typeHandler = EncryptTypeHandler.class)
    private String webhookUrl;
    private Boolean replyPushEnabled;
}
