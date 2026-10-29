package sa.datamine.invoice.security;

import sa.datamine.invoice.entity.AppUser;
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
    private final String roleLabel;

    public CustomUserDetails(AppUser user) {
        this.id = user.getIdUser();
        this.email = user.getEmail();
        this.displayName = user.getName();
        this.passwordHash = user.getPassword();
        this.roleCode = user.getRole().getCode();
        this.roleLabel = user.getRole().getValue();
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
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return true;
    }

    public Integer getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getRoleCode() {
        return roleCode;
    }

    public String getRoleLabel() {
        return roleLabel;
    }
}
