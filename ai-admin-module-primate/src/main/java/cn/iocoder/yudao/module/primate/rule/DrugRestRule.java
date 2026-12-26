package cn.iocoder.yudao.module.primate.rule;

import org.springframework.stereotype.Component;
import java.time.LocalDate;

@Component
public class DrugRestRule {
    public LocalDate restUntil(LocalDate administered, int restDays) {
        if (administered == null || restDays < 0) throw new IllegalArgumentException("给药日期不能为空，休药天数不能为负数");
        return administered.plusDays(restDays);
    }
    public void assertEligible(LocalDate restUntil, LocalDate operationDate) {
        if (restUntil != null && operationDate != null && !operationDate.isAfter(restUntil)) throw new IllegalStateException("动物仍处于休药期，禁止销售或实验转出");
    }
}
