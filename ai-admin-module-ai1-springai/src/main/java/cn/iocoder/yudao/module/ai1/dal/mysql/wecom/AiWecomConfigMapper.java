package cn.iocoder.yudao.module.ai1.dal.mysql.wecom;

import cn.iocoder.yudao.framework.mybatis.core.mapper.BaseMapperX;
import cn.iocoder.yudao.module.ai1.dal.dataobject.wecom.AiWecomConfigDO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface AiWecomConfigMapper extends BaseMapperX<AiWecomConfigDO> {
    default AiWecomConfigDO selectCurrent() {
        return selectOne(new LambdaQueryWrapper<AiWecomConfigDO>().last("LIMIT 1"));
    }
}
