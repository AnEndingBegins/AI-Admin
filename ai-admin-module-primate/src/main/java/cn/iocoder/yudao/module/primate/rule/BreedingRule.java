package cn.iocoder.yudao.module.primate.rule;

import org.springframework.stereotype.Component;

/** Prevents direct parent/offspring and full-sibling pairings; records the outcome with a breed event. */
@Component
public class BreedingRule {
    public String check(Long sireId, Long damId, Long sireSireId, Long sireDamId, Long damSireId, Long damDamId) {
        if (sireId == null || damId == null) return "PARENT_DATA_MISSING";
        if (sireId.equals(damId)) return "REJECTED_SELF_PAIR";
        if (sireId.equals(damSireId) || sireId.equals(damDamId) || damId.equals(sireSireId) || damId.equals(sireDamId)) return "REJECTED_PARENT_OFFSPRING";
        if ((sireSireId != null && (sireSireId.equals(damSireId) || sireSireId.equals(damDamId))) || (sireDamId != null && (sireDamId.equals(damSireId) || sireDamId.equals(damDamId)))) return "REJECTED_FULL_SIBLINGS";
        return "PASSED_TWO_GENERATION_CHECK";
    }
}
