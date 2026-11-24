package sa.datamine.invoice.config;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import sa.datamine.invoice.controller.ImportSessionCleaner;

@Configuration
@RequiredArgsConstructor
public class WebConfig implements WebMvcConfigurer {
    private final ImportSessionCleaner importSessionCleaner;

    /** Every page except the static files and the error page: they do not leave the import page. */
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(importSessionCleaner)
                .excludePathPatterns("/css/**", "/js/**", "/images/**", "/favicon.ico", "/error");
    }
}
