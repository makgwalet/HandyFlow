package za.co.handyflow.platform.contracting.api;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Puts the confidential-contract check in front of the contract routes (taken through an ObjectProvider so slice tests still load). */
@Configuration
@RequiredArgsConstructor
public class ContractAccessWebConfig implements WebMvcConfigurer {

    private final ObjectProvider<ContractAccessInterceptor> interceptor;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        ContractAccessInterceptor i = interceptor.getIfAvailable();
        if (i == null) return;
        registry.addInterceptor(i).addPathPatterns("/api/v1/contracts/**");
    }
}
