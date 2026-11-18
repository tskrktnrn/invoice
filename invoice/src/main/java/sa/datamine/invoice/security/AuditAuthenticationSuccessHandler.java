package sa.datamine.invoice.security;

import java.io.IOException;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.SavedRequestAwareAuthenticationSuccessHandler;
import sa.datamine.invoice.service.AuditService;

/**
 * Writes the login to the audit and forgets the failed logins of its email, then goes back to the page asked before
 * the login, or to the dashboard.
 */
public class AuditAuthenticationSuccessHandler extends SavedRequestAwareAuthenticationSuccessHandler {
    private final AuditService auditService;
    private final LoginAttemptService loginAttemptService;

    public AuditAuthenticationSuccessHandler(AuditService auditService, LoginAttemptService loginAttemptService) {
        this.auditService = auditService;
        this.loginAttemptService = loginAttemptService;
        setDefaultTargetUrl("/dashboard");
    }

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
                                        Authentication authentication) throws IOException, ServletException {
        loginAttemptService.succeeded(authentication.getName());
        auditService.record("LOGIN_SUCCESS", "Authentication", null, "Successful login",
                null, null, "SUCCESS", null);
        super.onAuthenticationSuccess(request, response, authentication);
    }
}
