package sa.datamine.invoice.security;

import java.io.IOException;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import sa.datamine.invoice.service.AuditService;

@RequiredArgsConstructor
public class AuditAuthenticationFailureHandler implements AuthenticationFailureHandler {
    private final AuditService auditService;
    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
                                        AuthenticationException exception) throws IOException, ServletException {
        auditService.record("LOGIN_FAILURE", "Authentication", request.getParameter("email"),
                "Failed login attempt", null, null, "FAILURE", null);
        response.sendRedirect("/login?error");
    }
}
