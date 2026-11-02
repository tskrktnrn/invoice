package sa.datamine.invoice.security;

import java.io.IOException;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import sa.datamine.invoice.service.AuditService;

@RequiredArgsConstructor
public class AuditAuthenticationSuccessHandler implements AuthenticationSuccessHandler {
    private final AuditService auditService;
    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
                                        Authentication authentication) throws IOException, ServletException {
        auditService.record("LOGIN_SUCCESS", "Authentication", null, "Successful login",
                null, null, "SUCCESS", null);
        response.sendRedirect("/dashboard");
    }
}
