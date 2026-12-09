package sa.datamine.invoice.security;

import java.io.Serial;
import java.io.Serializable;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.OidcUserInfo;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;

import sa.datamine.invoice.entity.AppUser;

/**
 * The signed-in user: the identity given by Microsoft Entra ID (ID token) together with the application account
 * (app_user) it is linked to. Built by EntraUserService at each sign-in. The role is the one of the token, already
 * saved on the account; it stays the same until the next sign-in.
 */
public class CustomUserDetails implements OidcUser, Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private final OidcUser identity;
    private final Integer id;
    private final String email;
    private final String displayName;
    private final String roleCode;

    public CustomUserDetails(AppUser user, OidcUser identity) {
        this.identity = identity;
        this.id = user.getIdUser();
        this.email = user.getEmail();
        this.displayName = user.getName();
        this.roleCode = user.getRole().getCode();
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + roleCode));
    }

    /** The email (instead of the Entra ID subject): name of the sessions and of the audit log, like before Entra ID. */
    @Override
    public String getName() {
        return email;
    }

    @Override
    public Map<String, Object> getClaims() {
        return identity.getClaims();
    }

    @Override
    public OidcUserInfo getUserInfo() {
        return identity.getUserInfo();
    }

    @Override
    public OidcIdToken getIdToken() {
        return identity.getIdToken();
    }

    @Override
    public Map<String, Object> getAttributes() {
        return identity.getAttributes();
    }

    public Integer getId() {
        return id;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getRoleCode() {
        return roleCode;
    }
}
