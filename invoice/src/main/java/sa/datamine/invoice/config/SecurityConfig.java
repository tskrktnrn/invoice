package sa.datamine.invoice.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.core.session.SessionRegistryImpl;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.session.HttpSessionEventPublisher;
import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.entity.Role;
import sa.datamine.invoice.security.AuditAuthenticationFailureHandler;
import sa.datamine.invoice.security.AuditAuthenticationSuccessHandler;
import sa.datamine.invoice.security.AuditLogoutHandler;
import sa.datamine.invoice.security.EntraUserService;
import sa.datamine.invoice.service.AuditService;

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

    /** Id of the Entra ID registration, part of the sign-in URLs: /oauth2/authorization/entra (login.html) and
     *  /login/oauth2/code/entra (the redirect URI registered in Entra ID). */
    private static final String ENTRA_REGISTRATION_ID = "entra";

    private final AuditService auditService;

    /**
     * The only way in: Microsoft Entra ID (OpenID Connect, authorization code with PKCE), for one tenant only. The
     * endpoints are written here instead of being discovered from the issuer, so the application starts even when
     * Microsoft cannot be reached; the issuer of every ID token is still checked.
     */
    @Bean
    public ClientRegistrationRepository clientRegistrationRepository(
            @Value("${invoice.entra.tenant-id}") String tenantId,
            @Value("${invoice.entra.client-id}") String clientId,
            @Value("${invoice.entra.client-secret}") String clientSecret) {
        if (tenantId.isBlank() || clientId.isBlank() || clientSecret.isBlank()) {
            throw new IllegalStateException("Sign-in with Microsoft Entra ID is not configured: set ENTRA_TENANT_ID, "
                    + "ENTRA_CLIENT_ID and ENTRA_CLIENT_SECRET (DEPLOYMENT_GUIDE.md, first setup).");
        }
        String authority = "https://login.microsoftonline.com/" + tenantId;
        ClientRegistration entra = ClientRegistration.withRegistrationId(ENTRA_REGISTRATION_ID)
                .clientName("Microsoft")
                .clientId(clientId)
                .clientSecret(clientSecret)
                // In the request body: a client secret of Entra ID may hold characters that Basic would need encoded.
                .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_POST)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .clientSettings(ClientRegistration.ClientSettings.builder().requireProofKey(true).build())
                .redirectUri("{baseUrl}/login/oauth2/code/{registrationId}")
                // profile: name and oid (the Entra ID object id, the link to app_user); email: the address.
                .scope("openid", "profile", "email")
                .authorizationUri(authority + "/oauth2/v2.0/authorize")
                .tokenUri(authority + "/oauth2/v2.0/token")
                .jwkSetUri(authority + "/discovery/v2.0/keys")
                .issuerUri(authority + "/v2.0")
                .build();
        return new InMemoryClientRegistrationRepository(entra);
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
    public SecurityFilterChain securityFilterChain(HttpSecurity http, EntraUserService entraUserService)
            throws Exception {
        http
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/login", "/error", "/css/**", "/js/**", "/images/**", "/favicon.ico").permitAll()
                .requestMatchers("/users/**", "/audit-logs/**", "/api/audit-logs/**").hasRole(Role.ADMINISTRATOR)
                // Validating a GP invoice: administrators only (also checked by GpInvoiceService).
                .requestMatchers("/gp-invoices/validate/**").hasRole(Role.ADMINISTRATOR)
                .anyRequest().authenticated()
            )
            .oauth2Login(oauth -> oauth
                // The page with the "Log in with Microsoft" button and the messages; Microsoft does the rest.
                .loginPage("/login")
                // Role from the token, application account created or updated (EntraUserService).
                .userInfoEndpoint(userInfo -> userInfo.oidcUserService(entraUserService))
                // One handler of each kind only (a second call replaces the first): both write the audit,
                // then redirect (saved page or dashboard on success, no role/unavailable/error on failure).
                .successHandler(new AuditAuthenticationSuccessHandler(auditService))
                .failureHandler(new AuditAuthenticationFailureHandler(auditService))
                .permitAll()
            )
            // Logs out of the application only: the Microsoft session of the browser (Outlook, Teams...) stays open.
            .logout(logout -> logout
                .addLogoutHandler(new AuditLogoutHandler(auditService))
                .deleteCookies("JSESSIONID")
                .permitAll()
            )
            .sessionManagement(session -> session
                .sessionFixation(fixation -> fixation.migrateSession())
                // Any number of sessions per user, all registered: a session closed by UserSessions
                // (role or status changed) goes back to the login page with its message.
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
