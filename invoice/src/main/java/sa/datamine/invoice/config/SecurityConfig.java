package sa.datamine.invoice.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.core.session.SessionRegistryImpl;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.session.HttpSessionEventPublisher;
import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.security.AuditAuthenticationFailureHandler;
import sa.datamine.invoice.security.AuditAuthenticationSuccessHandler;
import sa.datamine.invoice.security.AuditLogoutHandler;
import sa.datamine.invoice.security.CustomUserDetailsService;
import sa.datamine.invoice.security.LoginAttemptService;
import sa.datamine.invoice.security.LoginAuthenticationProvider;
import sa.datamine.invoice.service.AuditService;
import sa.datamine.invoice.entity.Role;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    /**
     * What a page may load: its own files, plus Bootstrap, Bootstrap Icons and Chart.js (jsDelivr) and the Inter font
     * (Google Fonts). No inline script or style: the JavaScript lives in /js, the CSS in /css.
     */
    private static final String CONTENT_SECURITY_POLICY = "default-src 'self'; "
            + "script-src 'self' https://cdn.jsdelivr.net; "
            + "style-src 'self' https://cdn.jsdelivr.net https://fonts.googleapis.com; "
            + "font-src 'self' https://cdn.jsdelivr.net https://fonts.gstatic.com; "
            + "img-src 'self' data:; "
            + "connect-src 'self'; "
            + "object-src 'none'; base-uri 'self'; form-action 'self'; frame-ancestors 'none'";

    private final AuditService auditService;
    private final LoginAttemptService loginAttemptService;

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /** The only login: blocked after too many failures, password checked before the status. */
    @Bean
    public AuthenticationProvider authenticationProvider(CustomUserDetailsService userDetailsService) {
        return new LoginAuthenticationProvider(userDetailsService, passwordEncoder(), loginAttemptService);
    }

    /** Open sessions of each user, so that UserSessions can close them. */
    @Bean
    public SessionRegistry sessionRegistry() {
        return new SessionRegistryImpl();
    }

    /** Tells the session registry when a session ends (logout, timeout). */
    @Bean
    public HttpSessionEventPublisher httpSessionEventPublisher() {
        return new HttpSessionEventPublisher();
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
                // One handler of each kind only (a second call replaces the first): both write the audit,
                // then redirect (saved page or dashboard on success, locked/unavailable/error on failure).
                .successHandler(new AuditAuthenticationSuccessHandler(auditService, loginAttemptService))
                .failureHandler(new AuditAuthenticationFailureHandler(auditService, loginAttemptService))
                .permitAll()
            )
            .logout(logout -> logout
                .addLogoutHandler(new AuditLogoutHandler(auditService))
                .deleteCookies("JSESSIONID")
                .permitAll()
            )
            .sessionManagement(session -> session
                .sessionFixation(fixation -> fixation.migrateSession())
                // Any number of sessions per user, all registered: a session closed by UserSessions
                // (role, status or password changed) goes back to the login page with its message.
                .sessionConcurrency(concurrency -> concurrency
                    .maximumSessions(-1)
                    .sessionRegistry(sessionRegistry())
                    .expiredUrl("/login?expired"))
            )
            .headers(headers -> headers
                .contentSecurityPolicy(csp -> csp.policyDirectives(CONTENT_SECURITY_POLICY))
            );
        return http.build();
    }
}
