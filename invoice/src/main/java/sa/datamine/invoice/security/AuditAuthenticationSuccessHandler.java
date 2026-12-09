package sa.datamine.invoice.security;

import java.io.IOException;
import java.util.Map;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.SavedRequestAwareAuthenticationSuccessHandler;
import sa.datamine.invoice.service.AuditService;

/**
 * Writes the sign-in to the audit, with the role given by Entra ID (so the audit log shows when a role changed), then
 * goes back to the page asked before the sign-in, or to the dashboard.
 */
public class AuditAuthenticationSuccessHandler extends SavedRequestAwareAuthenticationSuccessHandler {
    private final AuditService auditService;

    public AuditAuthenticationSuccessHandler(AuditService auditService) {
        this.auditService = auditService;
        setDefaultTargetUrl("/dashboard");
    }

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
                                        Authentication authentication) throws IOException, ServletException {
        Map<String, String> role = authentication.getPrincipal() instanceof CustomUserDetails user
                ? Map.of("role", user.getRoleCode()) : null;
        auditService.record("LOGIN_SUCCESS", "Authentication", null, "Successful login",
                null, null, "SUCCESS", role);
        super.onAuthenticationSuccess(request, response, authentication);
    }
}
