package cn.iocoder.yudao.module.primate.sharding;

import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.DynamicTableNameInnerInterceptor;
import cn.iocoder.yudao.framework.mybatis.core.util.MyBatisUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import javax.annotation.PostConstruct;
import javax.annotation.Resource;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** Disabled by default. Enable only after creating monthly tables and implementing cross-month reads. */
@Configuration
public class PrimateDynamicTableConfiguration {
    private static final Set<String> MONTHLY = new HashSet<>(Arrays.asList("primate_breed_record", "primate_health_record", "primate_drug_rest", "primate_audit_log"));
    @Value("${primate.sharding.enabled:false}") private boolean enabled;
    @Resource private MybatisPlusInterceptor interceptor;
    @PostConstruct public void configure() {
        if (!enabled) return;
        DynamicTableNameInnerInterceptor dynamic = new DynamicTableNameInnerInterceptor((sql, table) -> MONTHLY.contains(table) ? MonthlyTableNameStrategy.resolve(table) : table);
        // Keep the platform's lock rewrite last, as required by its MyBatis configuration.
        MyBatisUtils.addInterceptor(interceptor, dynamic, Math.max(0, interceptor.getInterceptors().size() - 1));
    }
}
