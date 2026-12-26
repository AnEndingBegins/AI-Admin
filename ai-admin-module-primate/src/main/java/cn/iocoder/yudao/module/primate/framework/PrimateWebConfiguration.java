package cn.iocoder.yudao.module.primate.framework;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import javax.annotation.Resource;

@Configuration
public class PrimateWebConfiguration implements WebMvcConfigurer {
    @Resource private BizAccessInterceptor bizAccessInterceptor;
    @Override public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(bizAccessInterceptor).addPathPatterns("/api/biz/**");
    }
}
