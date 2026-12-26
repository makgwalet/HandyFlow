package za.co.handyflow.platform.identity.verified;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
@RequiredArgsConstructor
public class VerifiedEmailWebConfig implements WebMvcConfigurer {

    private final ObjectProvider<VerifiedEmail> verified;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new VerifiedEmailInterceptor(verified)).addPathPatterns("/api/v1/**");
    }
}
