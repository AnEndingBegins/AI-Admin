package cn.iocoder.yudao.module.primate.controller.admin.animal;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.primate.dal.dataobject.animal.PrimateAnimalDO;
import cn.iocoder.yudao.module.primate.service.animal.PrimateAnimalService;
import cn.iocoder.yudao.module.primate.framework.PrimatePermissionEvaluator;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import javax.annotation.Resource;
import java.util.List;
import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

@Tag(name = "管理后台 - 灵长类动物档案")
@RestController
@RequestMapping("/api/biz/primate/animal")
@Validated
public class PrimateAnimalController {
    @Resource private PrimateAnimalService animalService;
    @Resource private PrimatePermissionEvaluator permissionEvaluator;
    @PostMapping @Operation(summary = "新增动物档案") @PreAuthorize("@primatePermission.hasPermission('primate:animal:create')")
    public CommonResult<Long> create(@RequestBody PrimateAnimalDO animal) { return success(animalService.create(animal)); }
    @PutMapping("/{id}") @Operation(summary = "更新动物档案") @PreAuthorize("@primatePermission.hasPermission('primate:animal:update')")
    public CommonResult<Boolean> update(@PathVariable Long id, @RequestBody PrimateAnimalDO animal) {
        PrimateAnimalDO existing = animalService.get(id);
        if (existing != null && existing.getCageId() != null && animal.getCageId() != null
                && !animal.getCageId().equals(existing.getCageId())
                && !permissionEvaluator.hasPermission("primate:cage:move")) {
            throw new AccessDeniedException("当前账号没有转笼权限，无法修改动物所在笼位");
        }
        animal.setId(id);
        animalService.update(animal);
        return success(true);
    }
    @GetMapping("/{id}") @Operation(summary = "查询动物档案") @PreAuthorize("@primatePermission.hasPermission('primate:animal:query')")
    public CommonResult<PrimateAnimalDO> get(@PathVariable Long id) { return success(animalService.get(id)); }
    @GetMapping @Operation(summary = "查询动物档案列表") @PreAuthorize("@primatePermission.hasPermission('primate:animal:list')")
    public CommonResult<List<PrimateAnimalDO>> list() { return success(animalService.list()); }
    @DeleteMapping("/{id}") @Operation(summary = "删除动物档案") @PreAuthorize("@primatePermission.hasPermission('primate:animal:delete')")
    public CommonResult<Boolean> delete(@PathVariable Long id) { animalService.delete(id); return success(true); }
}
