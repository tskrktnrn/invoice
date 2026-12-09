package sa.datamine.invoice.security;

import java.util.List;

import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;
import sa.datamine.invoice.entity.AppUser;
import sa.datamine.invoice.entity.Role;
import sa.datamine.invoice.entity.UserStatus;
import sa.datamine.invoice.exception.BusinessException;
import sa.datamine.invoice.service.AppUserService;

/**
 * Sign-in with Microsoft Entra ID, once Microsoft has checked the user and Spring Security the ID token:
 * <ol>
 *   <li>the role is the "roles" claim: the app roles of the Entra ID application, whose values are the role codes
 *       ADMINISTRATOR and MEMBER (the highest one when both are assigned). No role: refused (/login?norole);</li>
 *   <li>the application account is the one linked to the Entra ID object id ("oid"), or is created at the first
 *       sign-in; its name, email and role are updated from the token (AppUserService.signIn);</li>
 *   <li>an INACTIVE account is refused (/login?unavailable): an administrator of the application can block a person
 *       at once, without waiting for Entra ID.</li>
 * </ol>
 * Each refusal is an OAuth2AuthenticationException whose error description is the email (for the audit log), handled
 * by AuditAuthenticationFailureHandler.
 */
@Service
@RequiredArgsConstructor
public class EntraUserService implements OAuth2UserService<OidcUserRequest, OidcUser> {

    /** Error codes of the refusals, read by AuditAuthenticationFailureHandler. */
    public static final String NO_ROLE = "no_role";
    public static final String INACTIVE_ACCOUNT = "inactive_account";
    public static final String ACCOUNT_CONFLICT = "account_conflict";
    public static final String MISSING_CLAIM = "missing_claim";

    /** Length of app_user.name. */
    private static final int NAME_MAX = 150;

    private final OidcUserService delegate = new OidcUserService();
    private final AppUserService appUserService;

    @Override
    public OidcUser loadUser(OidcUserRequest request) {
        return signIn(delegate.loadUser(request));
    }

    /** The signed-in user for an identity checked by Microsoft. Kept apart from loadUser for the tests. */
    CustomUserDetails signIn(OidcUser identity) {
        String email = email(identity);
        String objectId = identity.getClaimAsString("oid");
        if (email == null || objectId == null || objectId.isBlank()) {
            throw refusal(MISSING_CLAIM, email);
        }
        String roleCode = roleCode(identity.getClaimAsStringList("roles"));
        if (roleCode == null) {
            throw refusal(NO_ROLE, email);
        }
        AppUser user;
        try {
            user = appUserService.signIn(objectId, email, name(identity, email), roleCode);
        } catch (BusinessException exception) {
            // The email belongs to another account, linked to another Entra ID object id.
            throw refusal(ACCOUNT_CONFLICT, email);
        }
        if (!UserStatus.ACTIVE.equals(user.getUserStatus().getCode())) {
            throw refusal(INACTIVE_ACCOUNT, email);
        }
        return new CustomUserDetails(user, identity);
    }

    /** Role code given by the app roles of the token: the highest one, or null when none of the application. */
    static String roleCode(List<String> roles) {
        if (roles == null) {
            return null;
        }
        if (roles.contains(Role.ADMINISTRATOR)) {
            return Role.ADMINISTRATOR;
        }
        return roles.contains(Role.MEMBER) ? Role.MEMBER : null;
    }

    /** The "email" claim, or the sign-in name (UPN) when the user has no mailbox: trimmed, lower case. */
    private static String email(OidcUser identity) {
        String email = identity.getEmail();
        if (email == null || email.isBlank()) {
            email = identity.getPreferredUsername();
        }
        return email == null || email.isBlank() ? null : email.trim().toLowerCase();
    }

    /** The display name of the token, or the email when there is none. */
    private static String name(OidcUser identity, String email) {
        String name = identity.getFullName();
        name = name == null || name.isBlank() ? email : name.trim();
        return name.substring(0, Math.min(name.length(), NAME_MAX));
    }

    private static OAuth2AuthenticationException refusal(String code, String email) {
        return new OAuth2AuthenticationException(new OAuth2Error(code, email, null));
    }
}
