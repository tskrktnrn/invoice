package sa.datamine.invoice.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import sa.datamine.invoice.entity.AppUser;
import sa.datamine.invoice.entity.UserHistory;
import sa.datamine.invoice.repository.AppUserRepository;
import sa.datamine.invoice.repository.RoleRepository;
import sa.datamine.invoice.repository.UserHistoryRepository;
import sa.datamine.invoice.repository.UserStatusRepository;
import sa.datamine.invoice.service.AppUserService;

/**
 * Creates the first administrator of an EMPTY database, so that no default account with a known password
 * ever has to exist (it replaces the test administrator that data.sql used to insert).
 *
 * Runs at startup, only when {@code invoice.bootstrap-admin.email} and {@code invoice.bootstrap-admin.password}
 * are both given AND the table app_user is empty. Otherwise it does nothing, so leaving the properties in the
 * configuration is harmless, but they should be removed after the first start (the Windows installer does it).
 * The password is hashed with the application's encoder (BCrypt) and never logged.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FirstAdminInitializer implements ApplicationRunner {

    private final AppUserRepository appUserRepository;
    private final RoleRepository roleRepository;
    private final UserStatusRepository userStatusRepository;
    private final UserHistoryRepository userHistoryRepository;
    private final PasswordEncoder passwordEncoder;
    private final TransactionTemplate transactionTemplate;

    @Value("${invoice.bootstrap-admin.email:}")
    private String email;

    @Value("${invoice.bootstrap-admin.name:}")
    private String name;

    @Value("${invoice.bootstrap-admin.password:}")
    private String password;

    @Override
    public void run(ApplicationArguments args) {
        if (email == null || email.isBlank() || password == null || password.isBlank()) {
            return;
        }
        try {
            Boolean created = transactionTemplate.execute(status -> createIfEmpty());
            if (Boolean.TRUE.equals(created)) {
                log.info("First administrator created: {}", email.trim());
            }
        } catch (RuntimeException e) {
            // Never stop the application for this: the administrator can still be created by hand.
            log.error("First administrator NOT created: {}", e.getMessage());
        }
    }

    private boolean createIfEmpty() {
        if (appUserRepository.count() > 0) {
            return false;
        }
        AppUserService.checkNewPassword(password, password);

        AppUser user = new AppUser();
        user.setEmail(email.trim());
        user.setName(name == null || name.isBlank() ? email.trim() : name.trim());
        user.setPassword(passwordEncoder.encode(password));
        user.setRole(roleRepository.findByCode("ADMINISTRATOR")
                .orElseThrow(() -> new IllegalStateException("Role ADMINISTRATOR not found: run data.sql first.")));
        user.setUserStatus(userStatusRepository.findByCode("ACTIVE")
                .orElseThrow(() -> new IllegalStateException("User status ACTIVE not found: run data.sql first.")));
        appUserRepository.save(user);

        UserHistory entry = new UserHistory();
        entry.setUser(user);
        entry.setUserStatus(user.getUserStatus());
        entry.setNote("First administrator (created at the first start)");
        userHistoryRepository.save(entry);
        return true;
    }
}
