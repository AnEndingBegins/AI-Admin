package cn.iocoder.yudao.module.primate.service.workflow;

import cn.iocoder.yudao.framework.security.core.LoginUser;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.module.primate.rule.BreedingRule;
import cn.iocoder.yudao.module.primate.rule.DrugRestRule;
import cn.iocoder.yudao.module.primate.sharding.MonthlyTableNameStrategy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.SimpleJdbcInsert;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import javax.annotation.Resource;
import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/** Transactional application services for the demonstration workflow. */
@Service
public class PrimateWorkflowService {
    @Resource private JdbcTemplate jdbc;
    @Resource private BreedingRule breedingRule;
    @Resource private DrugRestRule drugRestRule;
    private Long userId() { LoginUser u = SecurityFrameworkUtils.getLoginUser(); if (u == null) throw new IllegalStateException("请先登录"); return u.getId(); }
    private Long tenantId() { LoginUser u = SecurityFrameworkUtils.getLoginUser(); return u == null || u.getTenantId() == null ? 1L : u.getTenantId(); }
    private Long insert(String table, Map<String, Object> values) {
        values.put("biz_code", "primate"); values.put("tenant_id", tenantId());
        // Use only supplied columns so MySQL can apply DEFAULT values for created_at,
        // updated_at, status, and other optional database-managed fields.
        SimpleJdbcInsert statement = new SimpleJdbcInsert(jdbc).withTableName(table)
                .usingColumns(values.keySet().toArray(new String[0])).usingGeneratedKeyColumns("id");
        LocalDate date=LocalDate.now(); Object event=values.get("event_date"); if(event instanceof LocalDate) date=(LocalDate)event; else if(event instanceof Date) date=((Date)event).toLocalDate();
        final LocalDate shardDate=date;
        if(Arrays.asList("primate_breed_record","primate_health_record","primate_drug_rest","primate_audit_log").contains(table)) return MonthlyTableNameStrategy.within(shardDate, () -> statement.executeAndReturnKey(values).longValue());
        return statement.executeAndReturnKey(values).longValue();
    }
    private Map<String, Object> animal(long id) {
        List<Map<String,Object>> role=jdbc.queryForList("SELECT 1 FROM sso_user_role_rel ur JOIN sso_role r ON r.id=ur.role_id AND r.tenant_id=ur.tenant_id WHERE ur.user_id=? AND ur.biz_code='primate' AND ur.tenant_id=? AND r.data_scope='ALL' LIMIT 1",userId(),tenantId());
        String scope=role.isEmpty()?" AND (assigned_user_id="+userId()+" OR (owner_type='FOSTER' AND owner_customer_id IN (SELECT id FROM primate_customer WHERE user_id="+userId()+" AND tenant_id="+tenantId()+")))":"";
        List<Map<String,Object>> rows = jdbc.queryForList("SELECT * FROM primate_animal WHERE id=? AND biz_code='primate' AND tenant_id=? AND deleted=0"+scope, id, tenantId());
        if (rows.isEmpty()) throw new IllegalArgumentException("动物不存在或无权访问"); return rows.get(0);
    }
    private void audit(long animalId, String action, String detail) {
        insert("primate_audit_log", new HashMap<String,Object>() {{ put("animal_id", animalId); put("user_id", userId()); put("action", action); put("detail", detail); }});
    }
    @Transactional
    public Long move(long animalId, long cageId, String reason) {
        Map<String,Object> a = animal(animalId);
        List<Map<String,Object>> cages = jdbc.queryForList("SELECT * FROM primate_cage WHERE id=? AND biz_code='primate' AND tenant_id=? FOR UPDATE", cageId, tenantId());
        if (cages.isEmpty() || !"EMPTY".equals(cages.get(0).get("occupancy_status"))) throw new IllegalStateException("目标笼位不存在或已占用");
        Map<String,Object> target=cages.get(0); LocalDate today=LocalDate.now();
        if(target.get("isolation_start")!=null && !today.isBefore(((Date)target.get("isolation_start")).toLocalDate()) && (target.get("isolation_end")==null || !today.isAfter(((Date)target.get("isolation_end")).toLocalDate()))) throw new IllegalStateException("隔离笼位不能作为普通转入目标");
        Long old = a.get("cage_id") == null ? null : ((Number)a.get("cage_id")).longValue();
        if (old != null) jdbc.update("UPDATE primate_cage SET occupancy_status='EMPTY' WHERE id=? AND tenant_id=?", old, tenantId());
        jdbc.update("UPDATE primate_cage SET occupancy_status='OCCUPIED' WHERE id=? AND tenant_id=?", cageId, tenantId());
        jdbc.update("UPDATE primate_animal SET cage_id=?,updated_at=NOW() WHERE id=? AND tenant_id=?", cageId, animalId, tenantId());
        Long id = insert("primate_cage_move_record", new HashMap<String,Object>() {{ put("animal_id",animalId); put("from_cage_id",old); put("to_cage_id",cageId); put("move_time",Timestamp.valueOf(LocalDateTime.now())); put("reason",reason); put("operator_id",userId()); }});
        audit(animalId,"CAGE_MOVE","to="+cageId+", reason="+reason); return id;
    }
    @Transactional public Long agreement(long customerId, String number, LocalDate start, LocalDate end, BigDecimal fee) {
        if (end.isBefore(start) || fee.signum()<0) throw new IllegalArgumentException("协议日期或费用无效");
        Long id=insert("primate_foster_agreement", new HashMap<String,Object>() {{ put("customer_id",customerId); put("agreement_no",number); put("start_date",Date.valueOf(start)); put("end_date",Date.valueOf(end)); put("fee",fee); }});
        if(fee.signum()>0) insert("primate_foster_fee_ledger",new HashMap<String,Object>() {{ put("agreement_id",id); put("customer_id",customerId); put("entry_type","CHARGE"); put("amount",fee); put("entry_date",Date.valueOf(start)); put("remark","协议初始费用"); put("created_by",userId()); }});
        return id;
    }
    @Transactional public void bindFosterAnimal(long animalId, long agreementId) {
        animal(animalId); Map<String,Object> agreement=jdbc.queryForMap("SELECT customer_id,status,start_date,end_date FROM primate_foster_agreement WHERE id=? AND biz_code='primate' AND tenant_id=?",agreementId,tenantId());
        if(!"ACTIVE".equals(agreement.get("status"))) throw new IllegalStateException("寄养协议未生效");
        LocalDate today=LocalDate.now(); if(today.isBefore(((Date)agreement.get("start_date")).toLocalDate())||today.isAfter(((Date)agreement.get("end_date")).toLocalDate())) throw new IllegalStateException("当前日期不在协议托管期限内");
        jdbc.update("UPDATE primate_animal SET owner_type='FOSTER',owner_customer_id=?,foster_agreement_id=? WHERE id=? AND tenant_id=?",agreement.get("customer_id"),agreementId,animalId,tenantId()); audit(animalId,"FOSTER_BIND","agreement="+agreementId);
    }
    @Transactional public Long fee(long agreementId, String type, BigDecimal amount, LocalDate date, String remark) {
        if (!Arrays.asList("CHARGE","PAYMENT","REFUND").contains(type) || amount.signum()<=0) throw new IllegalArgumentException("费用类型或金额无效");
        Map<String,Object> row = jdbc.queryForMap("SELECT customer_id FROM primate_foster_agreement WHERE id=? AND biz_code='primate' AND tenant_id=?",agreementId,tenantId());
        return insert("primate_foster_fee_ledger", new HashMap<String,Object>() {{ put("agreement_id",agreementId); put("customer_id",row.get("customer_id")); put("entry_type",type); put("amount",amount); put("entry_date",Date.valueOf(date)); put("remark",remark); put("created_by",userId()); }});
    }
    @Transactional public Map<String,Object> breed(long sireId, long damId, Long infantId, String eventType, LocalDate date, String remark) {
        Map<String,Object> sire=animal(sireId), dam=animal(damId);
        if(!Arrays.asList("MATING","PREGNANCY","BIRTH","INFANT").contains(eventType)) throw new IllegalArgumentException("繁育事件类型无效");
        if("INFANT".equals(eventType) && infantId==null) throw new IllegalArgumentException("幼仔登记必须绑定幼仔档案");
        if(infantId!=null) { animal(infantId); jdbc.update("UPDATE primate_animal SET sire_id=?,dam_id=? WHERE id=? AND tenant_id=?",sireId,damId,infantId,tenantId()); }
        String check=breedingRule.check(sireId,damId,num(sire.get("sire_id")),num(sire.get("dam_id")),num(dam.get("sire_id")),num(dam.get("dam_id")));
        long id=insert("primate_breed_record",new HashMap<String,Object>() {{ put("animal_id",damId); put("infant_id",infantId); put("sire_id",sireId); put("dam_id",damId); put("event_type",eventType); put("event_date",Date.valueOf(date)); put("inbreeding_checked",true); put("inbreeding_result",check); put("approval_status","PENDING"); put("remark",remark); }});
        insert("primate_approval",new HashMap<String,Object>() {{ put("object_type","BREED"); put("object_id",id); put("status","PENDING"); put("applicant_id",userId()); }});
        audit(damId,"BREED_RECORD",check); return jdbc.queryForMap("SELECT * FROM primate_breed_record WHERE id=?",id);
    }
    private Long num(Object value) { return value == null ? null : ((Number)value).longValue(); }
    @Transactional public Long health(long animalId, String type, String diagnosis, String drug, Integer restDays) {
        if(!Arrays.asList("PATROL","VACCINE","DIAGNOSIS","TREATMENT").contains(type)) throw new IllegalArgumentException("健康记录类型无效");
        animal(animalId); long id=insert("primate_health_record",new HashMap<String,Object>() {{ put("animal_id",animalId); put("record_type",type); put("record_time",Timestamp.valueOf(LocalDateTime.now())); put("diagnosis",diagnosis); }});
        if (drug != null && !drug.trim().isEmpty()) {
            int days=restDays == null ? 0 : restDays; LocalDate today=LocalDate.now(); LocalDate until=drugRestRule.restUntil(today,days);
            List<Map<String,Object>> stock=jdbc.queryForList("SELECT id FROM primate_inventory_item WHERE item_name=? AND biz_code='primate' AND tenant_id=?",drug,tenantId());
            if(!stock.isEmpty()) this.stock(((Number)stock.get(0).get("id")).longValue(),"OUT",BigDecimal.ONE,"HEALTH-"+id);
            insert("primate_drug_rest",new HashMap<String,Object>() {{ put("animal_id",animalId); put("drug_name",drug); put("administered_at",Timestamp.valueOf(LocalDateTime.now())); put("rest_days",days); put("rest_until",Date.valueOf(until)); put("status","ACTIVE"); }});
        }
        audit(animalId,"HEALTH_"+type,diagnosis); return id;
    }
    @Transactional public Long item(String code,String name,String category,String unit) {
        return insert("primate_inventory_item",new HashMap<String,Object>() {{ put("item_code",code); put("item_name",name); put("category",category); put("unit",unit); put("quantity",BigDecimal.ZERO); }});
    }
    @Transactional public BigDecimal stock(long itemId, String type, BigDecimal quantity, String ref) {
        if (quantity.signum()<=0 || !("IN".equals(type)||"OUT".equals(type))) throw new IllegalArgumentException("库存类型或数量无效");
        int changed="IN".equals(type) ? jdbc.update("UPDATE primate_inventory_item SET quantity=quantity+? WHERE id=? AND biz_code='primate' AND tenant_id=?",quantity,itemId,tenantId()) : jdbc.update("UPDATE primate_inventory_item SET quantity=quantity-? WHERE id=? AND biz_code='primate' AND tenant_id=? AND quantity>=?",quantity,itemId,tenantId(),quantity);
        if(changed==0) throw new IllegalStateException("物料不存在或库存不足");
        insert("primate_inventory_txn",new HashMap<String,Object>() {{ put("item_id",itemId); put("txn_type",type); put("quantity",quantity); put("reference_no",ref); put("operator_id",userId()); }});
        return jdbc.queryForObject("SELECT quantity FROM primate_inventory_item WHERE id=? AND tenant_id=?",BigDecimal.class,itemId,tenantId());
    }
    @Transactional public Long assignment(long animalId,String project) {
        if (project == null || project.trim().isEmpty()) throw new IllegalArgumentException("实验项目编号不能为空");
        Map<String,Object> a=animal(animalId); if(!"OWNED".equals(a.get("owner_type"))) throw new IllegalStateException("该动物属于寄养客户，不能分配实验项目。请改选自有动物"); if(!"ACTIVE".equals(a.get("status"))) throw new IllegalStateException("该动物当前状态为“"+a.get("status")+"”，只有在养状态的动物可以分配实验"); ensureNoRest(animalId,LocalDate.now(),"分配实验");
        Long id=insert("primate_experiment_assignment",new HashMap<String,Object>() {{ put("animal_id",animalId); put("project_code",project); put("assigned_at",Timestamp.valueOf(LocalDateTime.now())); put("created_by",userId()); }});
        jdbc.update("UPDATE primate_animal SET status='ASSIGNED' WHERE id=? AND tenant_id=?",animalId,tenantId()); audit(animalId,"EXPERIMENT_ASSIGN",project); return id;
    }
    @Transactional public void recover(long assignmentId,String note) {
        List<Map<String,Object>> rows=jdbc.queryForList("SELECT animal_id,recovered_at FROM primate_experiment_assignment WHERE id=? AND biz_code='primate' AND tenant_id=?",assignmentId,tenantId());
        if(rows.isEmpty()) throw new IllegalArgumentException("实验分配记录不存在或无权访问");
        if(rows.get(0).get("recovered_at")!=null) throw new IllegalStateException("该实验分配记录已回收，无需重复操作");
        long animalId=((Number)rows.get(0).get("animal_id")).longValue(); animal(animalId);
        jdbc.update("UPDATE primate_experiment_assignment SET recovered_at=NOW(),recovery_note=? WHERE id=? AND tenant_id=?",note,assignmentId,tenantId());
        jdbc.update("UPDATE primate_animal SET status='ACTIVE' WHERE id=? AND tenant_id=?",animalId,tenantId()); audit(animalId,"EXPERIMENT_RECOVER",note);
    }
    @Transactional public Long shipment(long animalId,String type,String number) {
        Map<String,Object> a=animal(animalId); if(!"OWNED".equals(a.get("owner_type"))) throw new IllegalStateException("寄养动物不得销售或转出");
        ensureNoRest(animalId,LocalDate.now(),"申请销售或实验转出"); if(!"SALE".equals(type)&&!"EXPERIMENT".equals(type)) throw new IllegalArgumentException("出库类型无效");
        Integer pending=jdbc.queryForObject("SELECT COUNT(1) FROM primate_shipment WHERE animal_id=? AND tenant_id=? AND approval_status='PENDING'",Integer.class,animalId,tenantId()); if(pending!=null&&pending>0) throw new IllegalStateException("动物已有待审核出库申请");
        long id=insert("primate_shipment",new HashMap<String,Object>() {{ put("shipment_no",number); put("animal_id",animalId); put("shipment_type",type); put("requested_by",userId()); put("approval_status","PENDING"); }});
        insert("primate_approval",new HashMap<String,Object>() {{ put("object_type","SHIPMENT"); put("object_id",id); put("status","PENDING"); put("applicant_id",userId()); }}); return id;
    }
    @Transactional public void review(String type,long objectId,String decision,String note) {
        if(!Arrays.asList("APPROVED","REJECTED").contains(decision) || !Arrays.asList("SHIPMENT","BREED").contains(type)) throw new IllegalArgumentException("审批类型或状态无效");
        Map<String,Object> approval=jdbc.queryForMap("SELECT id FROM primate_approval WHERE object_type=? AND object_id=? AND status='PENDING' AND tenant_id=? FOR UPDATE",type,objectId,tenantId());
        if("BREED".equals(type)&&"APPROVED".equals(decision)) { Map<String,Object> b=jdbc.queryForMap("SELECT inbreeding_result FROM primate_breed_record WHERE id=? AND tenant_id=?",objectId,tenantId()); if(!String.valueOf(b.get("inbreeding_result")).startsWith("PASSED")) throw new IllegalStateException("近交校验未通过，不能批准繁育记录"); }
        if("SHIPMENT".equals(type)&&"APPROVED".equals(decision)) { Map<String,Object> s=jdbc.queryForMap("SELECT animal_id,shipment_type FROM primate_shipment WHERE id=? AND tenant_id=?",objectId,tenantId()); Map<String,Object> a=animal(((Number)s.get("animal_id")).longValue()); if(!"OWNED".equals(a.get("owner_type"))) throw new IllegalStateException("该动物属于寄养客户，不能审批出库"); ensureNoRest(((Number)s.get("animal_id")).longValue(),LocalDate.now(),"办理动物出库"); }
        jdbc.update("UPDATE primate_approval SET status=?,reviewer_id=?,review_note=?,reviewed_at=NOW() WHERE id=?",decision,userId(),note,approval.get("id"));
        String table="SHIPMENT".equals(type)?"primate_shipment":"primate_breed_record";
        jdbc.update("UPDATE "+table+" SET approval_status=? WHERE id=? AND tenant_id=?",decision,objectId,tenantId());
        if("SHIPMENT".equals(type)&&"APPROVED".equals(decision)) { Map<String,Object> s=jdbc.queryForMap("SELECT animal_id,shipment_type FROM primate_shipment WHERE id=? AND tenant_id=?",objectId,tenantId()); jdbc.update("UPDATE primate_shipment SET shipped_at=NOW(),approved_by=?,approved_at=NOW() WHERE id=? AND tenant_id=?",userId(),objectId,tenantId()); jdbc.update("UPDATE primate_animal SET status=? WHERE id=? AND tenant_id=?","SALE".equals(s.get("shipment_type"))?"SOLD":"ACTIVE",s.get("animal_id"),tenantId()); audit(((Number)s.get("animal_id")).longValue(),"SHIPMENT_"+s.get("shipment_type"),decision); }
    }
    private void ensureNoRest(long animalId,LocalDate date,String action) {
        List<Map<String,Object>> rests=jdbc.queryForList("SELECT drug_name,rest_until FROM primate_drug_rest WHERE animal_id=? AND biz_code='primate' AND tenant_id=? AND status='ACTIVE' AND rest_until>=? ORDER BY rest_until DESC LIMIT 1",animalId,tenantId(),Date.valueOf(date));
        if(!rests.isEmpty()) {
            Map<String,Object> rest=rests.get(0);
            throw new IllegalStateException("该动物正在使用“"+rest.get("drug_name")+"”，休药期截止日期为"+rest.get("rest_until")+"，暂不能"+action+"。请在休药期结束后重试");
        }
    }
    public List<Map<String,Object>> profile(String earTag) {
        Map<String,Object> found=jdbc.queryForMap("SELECT id FROM primate_animal WHERE ear_tag=? AND biz_code='primate' AND tenant_id=? AND deleted=0",earTag,tenantId()); long id=((Number)found.get("id")).longValue(); Map<String,Object> a=animal(id);
        List<Map<String,Object>> result=new ArrayList<>(); result.add(event("animal",a));
        result.addAll(events("breed", "SELECT * FROM primate_breed_record WHERE animal_id=? AND tenant_id=?",id));
        result.addAll(events("offspring_breed", "SELECT * FROM primate_breed_record WHERE infant_id=? AND tenant_id=?",id)); result.addAll(events("health","SELECT * FROM primate_health_record WHERE animal_id=? AND tenant_id=?",id));
        result.addAll(events("vaccine_plan","SELECT * FROM primate_vaccine_plan WHERE animal_id=? AND tenant_id=?",id));
        result.addAll(events("drug","SELECT * FROM primate_drug_rest WHERE animal_id=? AND tenant_id=?",id)); result.addAll(events("cage_move","SELECT * FROM primate_cage_move_record WHERE animal_id=? AND tenant_id=?",id));
        result.addAll(events("assignment","SELECT * FROM primate_experiment_assignment WHERE animal_id=? AND tenant_id=?",id)); result.addAll(events("shipment","SELECT * FROM primate_shipment WHERE animal_id=? AND tenant_id=?",id)); result.addAll(events("audit","SELECT * FROM primate_audit_log WHERE animal_id=? AND tenant_id=?",id));
        result.sort(Comparator.comparing(x -> timelineValue((Map<String,Object>)x.get("data")))); return result;
    }
    private String timelineValue(Map<String,Object> row) { for(String k:Arrays.asList("event_date","record_time","administered_at","move_time","assigned_at","shipped_at","created_at")) if(row.get(k)!=null) return String.valueOf(row.get(k)); return ""; }
    private List<Map<String,Object>> events(String kind,String sql,long id) { List<Map<String,Object>> out=new ArrayList<>(); for(Map<String,Object> row:jdbc.queryForList(sql,id,tenantId())) out.add(event(kind,row)); return out; }
    private Map<String,Object> event(String kind,Map<String,Object> row) { Map<String,Object> out=new LinkedHashMap<>(); out.put("type",kind); out.put("data",row); return out; }
    public List<Map<String,Object>> accessibleBiz() { return jdbc.queryForList("SELECT biz_code FROM sso_user_biz_rel WHERE user_id=? AND tenant_id=? ORDER BY biz_code",userId(),tenantId()); }
    public List<Map<String,Object>> menu(String biz) { return jdbc.queryForList("SELECT DISTINCT m.id,m.parent_id,m.menu_name,m.menu_type,m.permission_key,m.path,m.sort FROM sso_menu m JOIN sso_role_menu_rel rm ON rm.menu_id=m.id AND rm.biz_code=m.biz_code AND rm.tenant_id=m.tenant_id JOIN sso_user_role_rel ur ON ur.role_id=rm.role_id AND ur.biz_code=rm.biz_code AND ur.tenant_id=rm.tenant_id WHERE ur.user_id=? AND ur.biz_code=? AND ur.tenant_id=? ORDER BY m.parent_id,m.sort,m.id",userId(),biz,tenantId()); }
    public List<Map<String,Object>> cages() { return jdbc.queryForList("SELECT * FROM primate_cage WHERE biz_code='primate' AND tenant_id=? ORDER BY building,room,cage_no",tenantId()); }
    @Transactional public Long createCage(String building,String room,String cageNo) { return insert("primate_cage",new HashMap<String,Object>() {{ put("building",building); put("room",room); put("cage_no",cageNo); put("occupancy_status","EMPTY"); }}); }
    @Transactional public void isolateCage(long id,LocalDate start,LocalDate end) { if(end!=null&&end.isBefore(start)) throw new IllegalArgumentException("隔离结束日期不能早于开始日期"); jdbc.update("UPDATE primate_cage SET isolation_start=?,isolation_end=? WHERE id=? AND tenant_id=?",Date.valueOf(start),end==null?null:Date.valueOf(end),id,tenantId()); }
    @Transactional public Long customer(String name,String phone,Long user) { return insert("primate_customer",new HashMap<String,Object>() {{ put("name",name); put("phone",phone); put("user_id",user); }}); }
    @Transactional public Long vaccinePlan(long animalId,String vaccine,LocalDate planned) { animal(animalId); return insert("primate_vaccine_plan",new HashMap<String,Object>() {{ put("animal_id",animalId); put("vaccine_name",vaccine); put("planned_date",Date.valueOf(planned)); put("created_by",userId()); }}); }
    @Transactional public Long vaccinate(long planId,String diagnosis) {
        Map<String,Object> p=jdbc.queryForMap("SELECT animal_id,vaccine_name,status FROM primate_vaccine_plan WHERE id=? AND tenant_id=? FOR UPDATE",planId,tenantId());
        if(!"PLANNED".equals(p.get("status"))) throw new IllegalStateException("疫苗计划已处理");
        long animalId=((Number)p.get("animal_id")).longValue(); Long healthId=health(animalId,"VACCINE",diagnosis,null,null);
        jdbc.update("UPDATE primate_vaccine_plan SET status='DONE',health_record_id=? WHERE id=? AND tenant_id=?",healthId,planId,tenantId()); return healthId;
    }
    public List<Map<String,Object>> list(String type) {
        Map<String,String> tables=new HashMap<>(); tables.put("customers","primate_customer"); tables.put("agreements","primate_foster_agreement"); tables.put("fees","primate_foster_fee_ledger"); tables.put("breeding","primate_breed_record"); tables.put("health","primate_health_record"); tables.put("inventory","primate_inventory_item"); tables.put("inventory_txn","primate_inventory_txn"); tables.put("cage_moves","primate_cage_move_record"); tables.put("experiments","primate_experiment_assignment"); tables.put("shipments","primate_shipment"); tables.put("approvals","primate_approval"); tables.put("vaccines","primate_vaccine_plan");
        String table=tables.get(type); if(table==null) throw new IllegalArgumentException("未知列表类型");
        return jdbc.queryForList("SELECT * FROM "+table+" WHERE biz_code='primate' AND tenant_id=? ORDER BY id DESC",tenantId());
    }
}
