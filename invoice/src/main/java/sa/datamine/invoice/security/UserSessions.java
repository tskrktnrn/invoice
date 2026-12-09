package sa.datamine.invoice.security;

import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Open sessions of the users. The role and the status of a user are read at the login: when the status changes (Users
 * screen), or when a sign-in brings a new role from Entra ID, the other sessions of that user are closed, and its
 * next page asks for a login again (SecurityConfig, expiredUrl).
 */
@Component
@RequiredArgsConstructor
public class UserSessions {
    private final SessionRegistry sessionRegistry;

    /** Closes every session of the user, except the session of the current request (the user changing it). */
    public void expire(Integer idUser) {
        String currentSessionId = currentSessionId();
        sessionRegistry.getAllPrincipals().stream()
                .filter(principal -> principal instanceof CustomUserDetails user && user.getId().equals(idUser))
                .flatMap(principal -> sessionRegistry.getAllSessions(principal, false).stream())
                .filter(session -> !session.getSessionId().equals(currentSessionId))
                .forEach(SessionInformation::expireNow);
    }

    private static String currentSessionId() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            HttpSession session = attributes.getRequest().getSession(false);
            return session == null ? null : session.getId();
        }
        return null;
    }
}
