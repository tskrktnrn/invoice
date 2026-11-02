package sa.datamine.invoice.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.logout.LogoutHandler;
import sa.datamine.invoice.service.AuditService;

@RequiredArgsConstructor
public class AuditLogoutHandler implements LogoutHandler {
    private final AuditService auditService;
    @Override
    public void logout(HttpServletRequest request, HttpServletResponse response, Authentication authentication) {
        auditService.record("LOGOUT", "Authentication", null, "User logged out",
                null, null, "SUCCESS", null);
    }
}
