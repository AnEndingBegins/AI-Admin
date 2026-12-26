package cn.iocoder.yudao.module.primate.service.animal;

import cn.iocoder.yudao.module.primate.dal.dataobject.animal.PrimateAnimalDO;
import cn.iocoder.yudao.module.primate.dal.mysql.animal.PrimateAnimalMapper;
import cn.iocoder.yudao.module.primate.enums.AnimalStatusEnum;
import cn.iocoder.yudao.module.primate.enums.OwnerTypeEnum;
import cn.iocoder.yudao.module.primate.service.workflow.PrimateWorkflowService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.stereotype.Service;
import org.springframework.validation.annotation.Validated;
import javax.annotation.Resource;
import java.util.List;

@Service
@Validated
public class PrimateAnimalService {
    @Resource private PrimateAnimalMapper animalMapper;
    @Resource private JdbcTemplate jdbc;
    @Resource private PrimateWorkflowService workflowService;

    @Transactional
    public Long create(PrimateAnimalDO animal) {
        validate(animal);
        animal.setBizCode("primate");
        if (animal.getStatus() == null) animal.setStatus(AnimalStatusEnum.ACTIVE.name());
        if (animal.getCageId() != null) {
            int occupied=jdbc.update("UPDATE primate_cage SET occupancy_status='OCCUPIED' WHERE id=? AND biz_code='primate' AND tenant_id=? AND occupancy_status='EMPTY'",animal.getCageId(),tenantId());
            if(occupied==0) throw new IllegalStateException("目标笼位不存在或已占用");
        }
        animalMapper.insert(animal);
        audit(animal.getId(),"ANIMAL_CREATE","ear_tag="+animal.getEarTag());
        return animal.getId();
    }
    @Transactional
    public void update(PrimateAnimalDO animal) {
        if (animal.getId() == null) throw new IllegalArgumentException("动物ID不能为空");
        validate(animal);
        PrimateAnimalDO existing=get(animal.getId());
        if(existing==null) throw new IllegalArgumentException("动物不存在");
        if (animal.getCageId() != null && !animal.getCageId().equals(existing.getCageId())) {
            if (existing.getCageId() == null) {
                // First cage assignment is part of the animal profile, not a relocation.
                int assigned = jdbc.update("UPDATE primate_cage SET occupancy_status='OCCUPIED' WHERE id=? AND biz_code='primate' AND tenant_id=? AND occupancy_status='EMPTY'",
                        animal.getCageId(), tenantId());
                if (assigned == 0) throw new IllegalStateException("初始笼位不存在或已被其他动物占用");
                audit(animal.getId(), "INITIAL_CAGE_ASSIGN", "cage_id=" + animal.getCageId());
            } else {
                // Later cage changes keep the cage state, move history, and audit in one transaction.
                workflowService.move(animal.getId(), animal.getCageId(), "动物档案编辑转笼");
            }
        }
        animal.setBizCode("primate");
        if (animalMapper.update(animal, new LambdaQueryWrapper<PrimateAnimalDO>().eq(PrimateAnimalDO::getId, animal.getId()).eq(PrimateAnimalDO::getBizCode, "primate")) == 0) throw new IllegalArgumentException("动物不存在");
        audit(animal.getId(),"ANIMAL_UPDATE","ear_tag="+animal.getEarTag());
    }
    public PrimateAnimalDO get(Long id) {
        return animalMapper.selectOne(new LambdaQueryWrapper<PrimateAnimalDO>().eq(PrimateAnimalDO::getId, id).eq(PrimateAnimalDO::getBizCode, "primate").eq(PrimateAnimalDO::getDeleted, false));
    }
    public List<PrimateAnimalDO> list() {
        return animalMapper.selectList(new LambdaQueryWrapper<PrimateAnimalDO>().eq(PrimateAnimalDO::getBizCode, "primate").eq(PrimateAnimalDO::getDeleted, false).orderByDesc(PrimateAnimalDO::getId));
    }
    public void delete(Long id) {
        PrimateAnimalDO current=get(id);
        if(current==null) throw new IllegalArgumentException("动物不存在");
        PrimateAnimalDO patch = new PrimateAnimalDO(); patch.setId(id); patch.setDeleted(true);
        animalMapper.update(patch, new LambdaQueryWrapper<PrimateAnimalDO>().eq(PrimateAnimalDO::getId, id).eq(PrimateAnimalDO::getBizCode, "primate").eq(PrimateAnimalDO::getDeleted, false));
        if(current.getCageId()!=null) jdbc.update("UPDATE primate_cage SET occupancy_status='EMPTY' WHERE id=? AND tenant_id=?",current.getCageId(),tenantId());
        audit(id,"ANIMAL_DELETE","");
    }
    private Long tenantId() { cn.iocoder.yudao.framework.security.core.LoginUser u=cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils.getLoginUser(); return u==null||u.getTenantId()==null?1L:u.getTenantId(); }
    private void audit(Long animalId,String action,String detail) { cn.iocoder.yudao.framework.security.core.LoginUser u=cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils.getLoginUser(); jdbc.update("INSERT INTO primate_audit_log(biz_code,tenant_id,animal_id,user_id,action,detail) VALUES('primate',?,?,?, ?,?)",tenantId(),animalId,u.getId(),action,detail); }
    private void validate(PrimateAnimalDO animal) {
        if (animal.getEarTag() == null || animal.getEarTag().trim().isEmpty() || animal.getSpecies() == null || animal.getSpecies().trim().isEmpty()) throw new IllegalArgumentException("耳标与物种不能为空");
        if (animal.getOwnerType() == null) animal.setOwnerType(OwnerTypeEnum.OWNED.name());
        if (!java.util.Arrays.stream(OwnerTypeEnum.values()).anyMatch(x -> x.name().equals(animal.getOwnerType()))) throw new IllegalArgumentException("动物权属类型无效");
        if (animal.getStatus() != null && !java.util.Arrays.stream(AnimalStatusEnum.values()).anyMatch(x -> x.name().equals(animal.getStatus()))) throw new IllegalArgumentException("动物状态无效");
        if (OwnerTypeEnum.FOSTER.name().equals(animal.getOwnerType()) && animal.getOwnerCustomerId() == null) throw new IllegalArgumentException("寄养动物必须绑定客户");
        if (OwnerTypeEnum.FOSTER.name().equals(animal.getOwnerType())) {
            Integer exists=jdbc.queryForObject("SELECT COUNT(1) FROM primate_customer WHERE id=? AND biz_code='primate' AND tenant_id=?",Integer.class,animal.getOwnerCustomerId(),tenantId());
            if(exists==null||exists==0) throw new IllegalArgumentException("寄养客户不存在");
        }
    }
}
