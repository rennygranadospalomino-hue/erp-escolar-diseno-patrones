package com.premium.erp.saas;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
@EnableScheduling
public class SaasConfig implements WebMvcConfigurer {
    private final SaasService saas;

    public SaasConfig(SaasService saas) {
        this.saas = saas;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new AccesoPlanInterceptor(saas)).addPathPatterns("/api/v1/**");
    }
}
