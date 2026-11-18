package sa.datamine.invoice.security;

import java.io.IOException;
import java.util.Map;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import sa.datamine.invoice.service.AuditService;

/**
 * Writes the refused login to the audit, then goes back to the login page with its message: blocked by too many
 * failed logins (locked), inactive account with the right password (unavailable), anything else (error). Only a
 * wrong email or password is counted as a failed login.
 */
@RequiredArgsConstructor
public class AuditAuthenticationFailureHandler implements AuthenticationFailureHandler {
    private final AuditService auditService;
    private final LoginAttemptService loginAttemptService;

    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
                                        AuthenticationException exception) throws IOException, ServletException {
        String email = request.getParameter("email");
        String page;
        String reason;
        if (exception instanceof LockedException) {
            page = "/login?locked";
            reason = "too many failed logins";
        } else if (exception instanceof DisabledException) {
            page = "/login?unavailable";
            reason = "inactive account";
        } else {
            loginAttemptService.failed(email, request.getRemoteAddr());
            page = "/login?error";
            reason = "wrong email or password";
        }
        auditService.record("LOGIN_FAILURE", "Authentication", email, "Failed login attempt", null, null, "FAILURE",
                Map.of("reason", reason));
        response.sendRedirect(request.getContextPath() + page);
    }
}
