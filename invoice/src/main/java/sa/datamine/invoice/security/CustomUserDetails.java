package sa.datamine.invoice.security;

import sa.datamine.invoice.entity.AppUser;
import java.util.Collection;
import java.util.List;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

public class CustomUserDetails implements UserDetails{
    private final Integer id;
    private final String email;
    private final String displayName;
    private final String passwordHash;

    public CustomUserDetails(AppUser user) {
        this.id = user.getIdUser();
        this.email = user.getEmail();
        this.displayName = user.getName();
        this.passwordHash = user.getPassword();
    }

    @Override 
    public Collection<? extends GrantedAuthority> getAuthorities(){
        String role = Integer.valueOf(1).equals(id) ? "ADMIN" : "USER";
        return List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_" + role));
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

}
