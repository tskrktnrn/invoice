package sa.datamine.invoice.security;

import java.io.IOException;
import java.util.Map;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import sa.datamine.invoice.service.AuditService;

/**
 * Writes the refused sign-in to the audit, then goes back to the login page with its message: no role in the
 * application (norole), inactive account (unavailable), anything else (error): sign-in cancelled at Microsoft, token
 * refused, email of another account... The reason written is the error code (EntraUserService, or Microsoft's).
 */
@RequiredArgsConstructor
public class AuditAuthenticationFailureHandler implements AuthenticationFailureHandler {
    private final AuditService auditService;

    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
                                        AuthenticationException exception) throws IOException, ServletException {
        String code = null;
        String email = null;
        if (exception instanceof OAuth2AuthenticationException oauth) {
            code = oauth.getError().getErrorCode();
            // EntraUserService puts the email in the description; Microsoft's errors are not from this application.
            if (isApplicationRefusal(code)) {
                email = oauth.getError().getDescription();
            }
        }
        String page = switch (code == null ? "" : code) {
            case EntraUserService.NO_ROLE -> "/login?norole";
            case EntraUserService.INACTIVE_ACCOUNT -> "/login?unavailable";
            default -> "/login?error";
        };
        auditService.record("LOGIN_FAILURE", "Authentication", email, "Failed login attempt", null, null, "FAILURE",
                Map.of("reason", code == null ? exception.getClass().getSimpleName() : code));
        response.sendRedirect(request.getContextPath() + page);
    }

    private static boolean isApplicationRefusal(String code) {
        return EntraUserService.NO_ROLE.equals(code) || EntraUserService.INACTIVE_ACCOUNT.equals(code)
                || EntraUserService.ACCOUNT_CONFLICT.equals(code) || EntraUserService.MISSING_CLAIM.equals(code);
    }
}
