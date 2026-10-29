package sa.datamine.invoice.service;

import java.util.List;
import java.util.NoSuchElementException;

import sa.datamine.invoice.dto.UserFormDto;
import sa.datamine.invoice.entity.AppUser;
import sa.datamine.invoice.entity.Role;
import sa.datamine.invoice.exception.EmailAlreadyUsedException;
import sa.datamine.invoice.repository.AppUserRepository;
import sa.datamine.invoice.repository.RoleRepository;
import sa.datamine.invoice.repository.SpreadsheetHistoryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * User management (administrators only, enforced by Spring Security on the controller).
 * <ul>
 *   <li>An administrator cannot delete their own account, nor change their own role: so at least
 *       one administrator always remains.</li>
 *   <li>A user who appears in the history of a spreadsheet cannot be deleted (the history keeps who did what).</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class AppUserService {

    /** Rows per page of the user list. */
    public static final int LIST_PAGE_SIZE = 10;

    private final AppUserRepository appUserRepository;
    private final RoleRepository roleRepository;
    private final SpreadsheetHistoryRepository historyRepository;
    private final PasswordEncoder passwordEncoder;

    @Transactional(readOnly = true)
    public List<Role> findRoles() {
        return roleRepository.findAllByOrderByRoleLevelDesc();
    }

    /** Role preselected when registering: the least privileged one. */
    @Transactional(readOnly = true)
    public Integer defaultRoleId() {
        return roleRepository.findByCode(Role.MEMBER).map(Role::getIdRole).orElse(null);
    }

    /** One page of users whose name or email contains the search text (empty search = every user). */
    @Transactional(readOnly = true)
    public Page<AppUser> findPage(String search, int page) {
        String text = search == null ? "" : search.trim();
        return PageSupport.query(page, LIST_PAGE_SIZE,
                pageable -> appUserRepository.findByNameContainingIgnoreCaseOrEmailContainingIgnoreCaseOrderByNameAsc(
                        text, text, pageable));
    }

    @Transactional(readOnly = true)
    public UserFormDto findForm(Integer idUser) {
        AppUser user = appUserRepository.findWithRoleByIdUser(idUser)
                .orElseThrow(() -> new NoSuchElementException("User not found"));
        UserFormDto form = new UserFormDto();
        form.setIdUser(user.getIdUser());
        form.setName(user.getName());
        form.setEmail(user.getEmail());
        form.setRoleId(user.getRole().getIdRole());
        return form;
    }

    /** Registers a new user, or updates an existing one when the form carries an id. */
    @Transactional
    public AppUser save(UserFormDto form, Integer actorId) {
        return form.isCreation() ? register(form) : update(form, actorId);
    }

    private AppUser register(UserFormDto form) {
        String email = form.getEmail().trim().toLowerCase();
        if (appUserRepository.existsByEmail(email)) {
            throw new EmailAlreadyUsedException(email);
        }
        AppUser user = new AppUser();
        user.setName(form.getName().trim());
        user.setEmail(email);
        user.setPassword(passwordEncoder.encode(form.getPassword()));
        user.setRole(findRole(form.getRoleId()));
        return persist(user, email);
    }

    private AppUser update(UserFormDto form, Integer actorId) {
        AppUser user = appUserRepository.findWithRoleByIdUser(form.getIdUser())
                .orElseThrow(() -> new NoSuchElementException("User not found"));
        String email = form.getEmail().trim().toLowerCase();
        if (appUserRepository.existsByEmailAndIdUserNot(email, user.getIdUser())) {
            throw new EmailAlreadyUsedException(email);
        }

        Role role = findRole(form.getRoleId());
        boolean ownAccount = user.getIdUser().equals(actorId);
        if (ownAccount && !user.getRole().getIdRole().equals(role.getIdRole())) {
            throw new IllegalArgumentException("You cannot change your own role.");
        }

        user.setName(form.getName().trim());
        user.setEmail(email);
        user.setRole(role);
        if (form.hasPassword()) {
            user.setPassword(passwordEncoder.encode(form.getPassword()));
        }
        return persist(user, email);
    }

    /** Deletes a user, unless it is the acting administrator or the user appears in a history. */
    @Transactional
    public void delete(Integer idUser, Integer actorId) {
        if (idUser.equals(actorId)) {
            throw new IllegalArgumentException("You cannot delete your own account.");
        }
        AppUser user = appUserRepository.findById(idUser)
                .orElseThrow(() -> new NoSuchElementException("User not found"));
        if (historyRepository.existsByUser_IdUser(idUser)) {
            throw new IllegalArgumentException(
                    user.getName() + " appears in the history of spreadsheets and cannot be deleted.");
        }
        appUserRepository.delete(user);
        appUserRepository.flush();
    }

    private Role findRole(Integer idRole) {
        return roleRepository.findById(idRole)
                .orElseThrow(() -> new IllegalArgumentException("Unknown role"));
    }

    private AppUser persist(AppUser user, String email) {
        try {
            return appUserRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            throw new EmailAlreadyUsedException(email);
        }
    }
}
