package cn.iocoder.yudao.module.primate.dal.dataobject.animal;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@TableName("primate_animal")
public class PrimateAnimalDO {
    @TableId private Long id;
    private String bizCode = "primate";
    private String earTag;
    private String chipNo;
    private String species;
    private String sex;
    private LocalDate birthDate;
    private String source;
    private String status;
    private String ownerType;
    private Long ownerCustomerId;
    private Long cageId;
    private Long sireId;
    private Long damId;
    private Long assignedUserId;
    private Long fosterAgreementId;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Boolean deleted;
}
