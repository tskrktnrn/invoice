package sa.datamine.invoice.security;

import sa.datamine.invoice.entity.AppUser;
import sa.datamine.invoice.entity.UserStatus;
import java.util.Collection;
import java.util.List;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

public class CustomUserDetails implements UserDetails{
    private final Integer id;
    private final String email;
    private final String displayName;
    private final String passwordHash;
    private final String roleCode;
    private final String statusCode;

    public CustomUserDetails(AppUser user) {
        this.id = user.getIdUser();
        this.email = user.getEmail();
        this.displayName = user.getName();
        this.passwordHash = user.getPassword();
        this.roleCode = user.getRole().getCode();
        this.statusCode = user.getUserStatus().getCode();
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities(){
        return List.of(new SimpleGrantedAuthority("ROLE_" + roleCode));
    }

    @Override
    public String getPassword() {
        return passwordHash;
    }

    @Override
    public String getUsername() {
        return email;
    }

    @Override
    public boolean isEnabled() {
        // Spring Security refuses the login of a disabled account; the login page then shows "Unavailable account".
        return UserStatus.ACTIVE.equals(statusCode);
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
