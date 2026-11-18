package sa.datamine.invoice.security;

import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.authentication.WebAuthenticationDetails;

/**
 * Login with an email and a password, in this order:
 * <ol>
 *   <li>an email or an IP address blocked by too many failed logins is refused (LoginAttemptService);</li>
 *   <li>the password is checked;</li>
 *   <li>only then the status: an inactive account is refused (DisabledException, "unavailable account" message).
 *       Checked after the password, so the message never tells a stranger that an account exists.</li>
 * </ol>
 */
public class LoginAuthenticationProvider extends DaoAuthenticationProvider {

    private final LoginAttemptService loginAttemptService;

    public LoginAuthenticationProvider(UserDetailsService userDetailsService, PasswordEncoder passwordEncoder,
                                       LoginAttemptService loginAttemptService) {
        super(userDetailsService);
        this.loginAttemptService = loginAttemptService;
        setPasswordEncoder(passwordEncoder);
        // The accounts are never locked nor expired: nothing is checked before the password.
        setPreAuthenticationChecks(user -> { });
        setPostAuthenticationChecks(user -> {
            if (!user.isEnabled()) {
                throw new DisabledException("User account is disabled");
            }
        });
    }

    @Override
    public Authentication authenticate(Authentication authentication) throws AuthenticationException {
        if (loginAttemptService.isBlocked(authentication.getName(), remoteAddress(authentication))) {
            throw new LockedException("Too many failed logins");
        }
        return super.authenticate(authentication);
    }

    /** IP address of the login request (the address that reached the server, never a header sent by the browser). */
    private static String remoteAddress(Authentication authentication) {
        return authentication.getDetails() instanceof WebAuthenticationDetails details
                ? details.getRemoteAddress() : null;
    }
}
