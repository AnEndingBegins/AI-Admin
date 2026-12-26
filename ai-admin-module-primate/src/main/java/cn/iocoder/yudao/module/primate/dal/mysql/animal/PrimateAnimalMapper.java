package cn.iocoder.yudao.module.primate.dal.mysql.animal;

import cn.iocoder.yudao.module.primate.dal.dataobject.animal.PrimateAnimalDO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface PrimateAnimalMapper extends BaseMapper<PrimateAnimalDO> { }
