package sa.datamine.invoice.service;

import java.util.List;

import sa.datamine.invoice.dto.RegisterRequestDto;
import sa.datamine.invoice.entity.AppUser;
import sa.datamine.invoice.entity.Role;
import sa.datamine.invoice.exception.EmailAlreadyUsedException;
import sa.datamine.invoice.repository.AppUserRepository;
import sa.datamine.invoice.repository.RoleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;


@Service
@RequiredArgsConstructor
public class AppUserService {
    
    private final AppUserRepository appUserRepository;
    private final RoleRepository roleRepository;
    private final PasswordEncoder passwordEncoder;

    @Transactional (readOnly = true)
    public List<Role> findRoles() {
        return roleRepository.findAllByOrderByRoleLevelDesc();
    }

    @Transactional (readOnly = true)
    public Integer defaultRoleId() {
        return roleRepository.findByCode(Role.MEMBER).map(Role::getIdRole).orElse(null);
    }

    @Transactional 
    public AppUser register(RegisterRequestDto request) {
        String email = request.getEmail().trim().toLowerCase();
        if(appUserRepository.existsByEmail(email)) {
            throw new EmailAlreadyUsedException(email);
        }
        Role role = roleRepository.findById(request.getRoleId())
                .orElseThrow(() -> new IllegalArgumentException("Unknown role"));
        AppUser user = new AppUser();
        user.setName(request.getName());
        user.setEmail(email);
        user.setPassword(passwordEncoder.encode(request.getPassword()));
        user.setRole(role);
        try {
            return appUserRepository.save(user);
        } catch (DataIntegrityViolationException e) {
            throw new EmailAlreadyUsedException(email);
        }
    }
}
