package cn.iocoder.yudao.module.ai1.dal.dataobject.feishu;

import cn.iocoder.yudao.framework.mybatis.core.type.EncryptTypeHandler;
import cn.iocoder.yudao.framework.tenant.core.db.TenantBaseDO;
import com.baomidou.mybatisplus.annotation.KeySequence;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

@TableName(value = "ai1_feishu_config", autoResultMap = true)
@KeySequence("ai1_feishu_config_seq")
@Data
@EqualsAndHashCode(callSuper = true)
public class AiFeishuConfigDO extends TenantBaseDO {

    @TableId
    private Long id;

    private String appId;
    @TableField(typeHandler = EncryptTypeHandler.class)
    private String appSecret;
    private String receiverOpenId;
    private Boolean chatEnabled;
    private Boolean autoPushEnabled;
    private Long agentId;
}
