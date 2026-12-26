package cn.iocoder.yudao.module.primate.controller.admin.workflow;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.primate.service.workflow.PrimateWorkflowService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import javax.annotation.Resource;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

@Tag(name="管理后台 - 灵长类业务流程")
@RestController
@RequestMapping("/api/biz/primate")
public class PrimateWorkflowController {
    @Resource private PrimateWorkflowService service;
    private String text(Map<String,Object> body,String key) { Object v=body.get(key); if(v==null) throw new IllegalArgumentException(key+"不能为空"); return String.valueOf(v); }
    private Long number(Map<String,Object> body,String key) { return Long.valueOf(text(body,key)); }
    private LocalDate date(Map<String,Object> body,String key) { return LocalDate.parse(text(body,key)); }

    @PostMapping("/cages/{animalId}/move") @Operation(summary="转笼转群") @PreAuthorize("@primatePermission.hasPermission('primate:cage:move')")
    public CommonResult<Long> move(@PathVariable long animalId,@RequestBody Map<String,Object> b) { return success(service.move(animalId,number(b,"cage_id"),String.valueOf(b.getOrDefault("reason","")))); }
    @GetMapping("/cage-moves") @Operation(summary="转笼转群记录列表") @PreAuthorize("@primatePermission.hasPermission('primate:cage:list')")
    public CommonResult<List<Map<String,Object>>> cageMoves() { return success(service.list("cage_moves")); }
    @PostMapping("/foster/agreements") @Operation(summary="创建寄养协议") @PreAuthorize("@primatePermission.hasPermission('primate:foster:manage')")
    public CommonResult<Long> agreement(@RequestBody Map<String,Object> b) { return success(service.agreement(number(b,"customer_id"),text(b,"agreement_no"),date(b,"start_date"),date(b,"end_date"),new BigDecimal(text(b,"fee")))); }
    @GetMapping("/foster/agreements") @Operation(summary="寄养协议列表") @PreAuthorize("@primatePermission.hasPermission('primate:foster:list')")
    public CommonResult<List<Map<String,Object>>> agreements() { return success(service.list("agreements")); }
    @GetMapping("/foster/customers") @Operation(summary="寄养客户列表") @PreAuthorize("@primatePermission.hasPermission('primate:foster:list')")
    public CommonResult<List<Map<String,Object>>> customers() { return success(service.list("customers")); }
    @GetMapping("/foster/fees") @Operation(summary="寄养费用台账") @PreAuthorize("@primatePermission.hasPermission('primate:foster:list')")
    public CommonResult<List<Map<String,Object>>> fees() { return success(service.list("fees")); }
    @PutMapping("/foster/animals/{animalId}") @Operation(summary="绑定寄养客户") @PreAuthorize("@primatePermission.hasPermission('primate:foster:manage')")
    public CommonResult<Boolean> foster(@PathVariable long animalId,@RequestBody Map<String,Object> b) { service.bindFosterAnimal(animalId,number(b,"agreement_id")); return success(true); }
    @PostMapping("/foster/fees") @Operation(summary="登记寄养费用") @PreAuthorize("@primatePermission.hasPermission('primate:foster:manage')")
    public CommonResult<Long> fee(@RequestBody Map<String,Object> b) { return success(service.fee(number(b,"agreement_id"),text(b,"entry_type"),new BigDecimal(text(b,"amount")),date(b,"entry_date"),String.valueOf(b.getOrDefault("remark","")))); }
    @PostMapping("/breeding") @Operation(summary="登记繁育事件并执行谱系校验") @PreAuthorize("@primatePermission.hasPermission('primate:breed:create')")
    public CommonResult<Map<String,Object>> breed(@RequestBody Map<String,Object> b) { return success(service.breed(number(b,"sire_id"),number(b,"dam_id"),b.get("infant_id")==null?null:number(b,"infant_id"),text(b,"event_type"),date(b,"event_date"),String.valueOf(b.getOrDefault("remark","")))); }
    @GetMapping("/breeding") @Operation(summary="繁育记录列表") @PreAuthorize("@primatePermission.hasPermission('primate:breed:list')")
    public CommonResult<List<Map<String,Object>>> breeds() { return success(service.list("breeding")); }
    @PostMapping("/breeding/{id}/review") @Operation(summary="审核繁育记录") @PreAuthorize("@primatePermission.hasPermission('primate:breed:review')")
    public CommonResult<Boolean> reviewBreed(@PathVariable long id,@RequestBody Map<String,Object> b) { service.review("BREED",id,text(b,"status"),String.valueOf(b.getOrDefault("note",""))); return success(true); }
    @PostMapping("/health") @Operation(summary="登记巡栏诊疗疫苗或用药") @PreAuthorize("@primatePermission.hasPermission('primate:health:create')")
    public CommonResult<Long> health(@RequestBody Map<String,Object> b) { return success(service.health(number(b,"animal_id"),text(b,"record_type"),String.valueOf(b.getOrDefault("diagnosis","")),b.get("drug_name")==null?null:String.valueOf(b.get("drug_name")),b.get("rest_days")==null?0:Integer.valueOf(String.valueOf(b.get("rest_days"))))); }
    @GetMapping("/health") @Operation(summary="兽医健康记录列表") @PreAuthorize("@primatePermission.hasPermission('primate:health:list')")
    public CommonResult<List<Map<String,Object>>> healthList() { return success(service.list("health")); }
    @PostMapping("/inventory/items") @Operation(summary="建立药品耗材档案") @PreAuthorize("@primatePermission.hasPermission('primate:inventory:manage')")
    public CommonResult<Long> item(@RequestBody Map<String,Object> b) { return success(service.item(text(b,"item_code"),text(b,"item_name"),text(b,"category"),text(b,"unit"))); }
    @GetMapping("/inventory/items") @Operation(summary="物料库存列表") @PreAuthorize("@primatePermission.hasPermission('primate:inventory:list')")
    public CommonResult<List<Map<String,Object>>> items() { return success(service.list("inventory")); }
    @PostMapping("/inventory/{itemId}/transactions") @Operation(summary="物料出入库") @PreAuthorize("@primatePermission.hasPermission('primate:inventory:manage')")
    public CommonResult<BigDecimal> stock(@PathVariable long itemId,@RequestBody Map<String,Object> b) { return success(service.stock(itemId,text(b,"txn_type"),new BigDecimal(text(b,"quantity")),String.valueOf(b.getOrDefault("reference_no","")))); }
    @GetMapping("/inventory/transactions") @Operation(summary="库存流水列表") @PreAuthorize("@primatePermission.hasPermission('primate:inventory:list')")
    public CommonResult<List<Map<String,Object>>> stockHistory() { return success(service.list("inventory_txn")); }
    @PostMapping("/experiments") @Operation(summary="分配动物到实验项目") @PreAuthorize("@primatePermission.hasPermission('primate:experiment:assign')")
    public CommonResult<Long> assign(@RequestBody Map<String,Object> b) { return success(service.assignment(number(b,"animal_id"),text(b,"project_code"))); }
    @GetMapping("/experiments") @Operation(summary="实验分配与回收列表") @PreAuthorize("@primatePermission.hasPermission('primate:experiment:list')")
    public CommonResult<List<Map<String,Object>>> experiments() { return success(service.list("experiments")); }
    @PostMapping("/experiments/{id}/recover") @Operation(summary="回收实验动物") @PreAuthorize("@primatePermission.hasPermission('primate:experiment:recover')")
    public CommonResult<Boolean> recover(@PathVariable long id,@RequestBody Map<String,Object> b) { service.recover(id,String.valueOf(b.getOrDefault("note",""))); return success(true); }
    @PostMapping("/shipments") @Operation(summary="申请销售或实验出库") @PreAuthorize("@primatePermission.hasPermission('primate:shipment:create')")
    public CommonResult<Long> shipment(@RequestBody Map<String,Object> b) { return success(service.shipment(number(b,"animal_id"),text(b,"shipment_type"),text(b,"shipment_no"))); }
    @GetMapping("/shipments") @Operation(summary="出库申请与记录列表") @PreAuthorize("@primatePermission.hasPermission('primate:shipment:list')")
    public CommonResult<List<Map<String,Object>>> shipments() { return success(service.list("shipments")); }
    @PostMapping("/shipments/{id}/review") @Operation(summary="审批并办理动物出库") @PreAuthorize("@primatePermission.hasPermission('primate:shipment:review')")
    public CommonResult<Boolean> reviewShipment(@PathVariable long id,@RequestBody Map<String,Object> b) { service.review("SHIPMENT",id,text(b,"status"),String.valueOf(b.getOrDefault("note",""))); return success(true); }
    @PostMapping("/cages") @Operation(summary="创建栏舍笼位") @PreAuthorize("@primatePermission.hasPermission('primate:cage:manage')")
    public CommonResult<Long> createCage(@RequestBody Map<String,Object> b) { return success(service.createCage(text(b,"building"),text(b,"room"),text(b,"cage_no"))); }
    @GetMapping("/cages") @Operation(summary="栏舍笼位列表") @PreAuthorize("@primatePermission.hasPermission('primate:cage:list')")
    public CommonResult<List<Map<String,Object>>> cages() { return success(service.cages()); }
    @PutMapping("/cages/{id}/isolation") @Operation(summary="设置笼位隔离期") @PreAuthorize("@primatePermission.hasPermission('primate:cage:manage')")
    public CommonResult<Boolean> isolate(@PathVariable long id,@RequestBody Map<String,Object> b) { service.isolateCage(id,date(b,"start_date"),b.get("end_date")==null?null:date(b,"end_date")); return success(true); }
    @PostMapping("/customers") @Operation(summary="创建寄养客户") @PreAuthorize("@primatePermission.hasPermission('primate:foster:manage')")
    public CommonResult<Long> customer(@RequestBody Map<String,Object> b) { return success(service.customer(text(b,"name"),String.valueOf(b.getOrDefault("phone","")),b.get("user_id")==null?null:number(b,"user_id"))); }
    @PostMapping("/vaccines/plans") @Operation(summary="创建疫苗计划") @PreAuthorize("@primatePermission.hasPermission('primate:health:create')")
    public CommonResult<Long> vaccinePlan(@RequestBody Map<String,Object> b) { return success(service.vaccinePlan(number(b,"animal_id"),text(b,"vaccine_name"),date(b,"planned_date"))); }
    @GetMapping("/vaccines/plans") @Operation(summary="疫苗计划列表") @PreAuthorize("@primatePermission.hasPermission('primate:health:list')")
    public CommonResult<List<Map<String,Object>>> vaccines() { return success(service.list("vaccines")); }
    @PostMapping("/vaccines/plans/{id}/administer") @Operation(summary="执行疫苗接种计划") @PreAuthorize("@primatePermission.hasPermission('primate:health:create')")
    public CommonResult<Long> vaccinate(@PathVariable long id,@RequestBody Map<String,Object> b) { return success(service.vaccinate(id,String.valueOf(b.getOrDefault("diagnosis","接种完成")))); }
    @GetMapping("/archive/{earTag}") @Operation(summary="按耳标查询一猴一档") @PreAuthorize("@primatePermission.hasPermission('primate:archive:list')")
    public CommonResult<List<Map<String,Object>>> archive(@PathVariable String earTag) { return success(service.profile(earTag)); }
}
