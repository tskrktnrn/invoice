package sa.datamine.invoice.service;

import sa.datamine.invoice.dto.RegisterRequestDto;
import sa.datamine.invoice.entity.AppUser;
import sa.datamine.invoice.exception.EmailAlreadyUsedException;
import sa.datamine.invoice.repository.AppUserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AppUserService {
    
    private final AppUserRepository appUserRepository;
    private final PasswordEncoder passwordEncoder;

    @Transactional 
    public AppUser register(RegisterRequestDto request) {
        String email = request.getEmail().trim().toLowerCase();
        if(appUserRepository.existsByEmail(email)) {
            throw new EmailAlreadyUsedException(email);
        }
        AppUser user = new AppUser();
        user.setName(request.getName());
        user.setEmail(email);
        user.setPassword(passwordEncoder.encode(request.getPassword()));
        try {
            return appUserRepository.save(user);
        } catch (DataIntegrityViolationException e) {
            throw new EmailAlreadyUsedException(email);
        }
    }
}
