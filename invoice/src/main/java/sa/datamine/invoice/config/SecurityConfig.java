package sa.datamine.invoice.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.security.AuditAuthenticationFailureHandler;
import sa.datamine.invoice.security.AuditAuthenticationSuccessHandler;
import sa.datamine.invoice.security.AuditLogoutHandler;
import sa.datamine.invoice.service.AuditService;
import sa.datamine.invoice.entity.Role;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {
    private final AuditService auditService;
    @Bean 
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/login", "/error", "/css/**", "/js/**", "/images/**", "/favicon.ico").permitAll()
                .requestMatchers("/users/**", "/audit-logs/**", "/api/audit-logs/**").hasRole(Role.ADMINISTRATOR)
                // Validating a GP invoice: administrators only (also checked by GpInvoiceService).
                .requestMatchers("/gp-invoices/validate/**").hasRole(Role.ADMINISTRATOR)
                .anyRequest().authenticated()
            )
            .formLogin(form -> form
                .loginPage("/login")
                .usernameParameter("email")
                .passwordParameter("password")
                // One handler of each kind only (a second call replaces the first): both write the audit,
                // then redirect (saved page or dashboard on success, unavailable/error on failure).
                .successHandler(new AuditAuthenticationSuccessHandler(auditService))
                .failureHandler(new AuditAuthenticationFailureHandler(auditService))
                .permitAll()
            )
            .logout(logout -> logout
                .logoutUrl("/logout")
                .logoutSuccessUrl("/login?logout")
                .addLogoutHandler(new AuditLogoutHandler(auditService))
                .invalidateHttpSession(true)
                .deleteCookies("JSESSIONID")
                .permitAll()
            )
            .sessionManagement(session -> session
                .sessionFixation(fixation -> fixation.migrateSession())
            );
        return http.build();    
    }
}
