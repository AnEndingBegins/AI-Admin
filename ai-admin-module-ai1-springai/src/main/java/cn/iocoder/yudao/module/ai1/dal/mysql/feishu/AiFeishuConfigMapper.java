package cn.iocoder.yudao.module.ai1.dal.mysql.feishu;

import cn.iocoder.yudao.framework.mybatis.core.mapper.BaseMapperX;
import cn.iocoder.yudao.module.ai1.dal.dataobject.feishu.AiFeishuConfigDO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface AiFeishuConfigMapper extends BaseMapperX<AiFeishuConfigDO> {

    default AiFeishuConfigDO selectCurrent() {
        return selectOne(new LambdaQueryWrapper<AiFeishuConfigDO>().last("LIMIT 1"));
    }
}
