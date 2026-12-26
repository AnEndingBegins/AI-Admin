package cn.iocoder.yudao.module.ai1.dal.mysql.wecomsmart;
import cn.iocoder.yudao.framework.mybatis.core.mapper.BaseMapperX;
import cn.iocoder.yudao.module.ai1.dal.dataobject.wecomsmart.AiWecomSmartConfigDO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.apache.ibatis.annotations.Mapper;
@Mapper
public interface AiWecomSmartConfigMapper extends BaseMapperX<AiWecomSmartConfigDO> {
    default AiWecomSmartConfigDO selectCurrent() {
        return selectOne(new LambdaQueryWrapper<AiWecomSmartConfigDO>().last("LIMIT 1"));
    }
}
