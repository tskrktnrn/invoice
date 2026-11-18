package sa.datamine.invoice.service;

import java.util.List;

import sa.datamine.invoice.dto.UserFormDto;
import sa.datamine.invoice.entity.AppUser;
import sa.datamine.invoice.entity.Role;
import sa.datamine.invoice.entity.UserHistory;
import sa.datamine.invoice.entity.UserStatus;
import sa.datamine.invoice.exception.BusinessException;
import sa.datamine.invoice.exception.FieldException;
import sa.datamine.invoice.exception.NotFoundException;
import sa.datamine.invoice.repository.AppUserRepository;
import sa.datamine.invoice.repository.RoleRepository;
import sa.datamine.invoice.repository.UserHistoryRepository;
import sa.datamine.invoice.repository.UserStatusRepository;
import sa.datamine.invoice.security.UserSessions;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * User management (administrators only, enforced by Spring Security on the controller).
 * <ul>
 *   <li>A new user is ACTIVE unless the administrator chooses otherwise. Only an ACTIVE user can log in.</li>
 *   <li>Every status given to a user, at registration and at each change, is written to the history
 *       of the user, with who did it and an optional note.</li>
 *   <li>A user is never deleted: setting the status to INACTIVE is the way to retire an account.</li>
 *   <li>An administrator cannot change their own role or status: so at least one active administrator always remains.</li>
 *   <li>A password is chosen at registration; afterwards only its owner changes it (current password required).</li>
 *   <li>A change of role, status or password closes the other open sessions of the user: it applies at once.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class AppUserService {

    /** Rows per page of the user list. */
    public static final int LIST_PAGE_SIZE = 10;

    /** Rows per page of the history of a user. */
    public static final int HISTORY_PAGE_SIZE = 5;

    /** Length of a password: 72 is the limit of BCrypt (bytes). */
    private static final int PASSWORD_MIN = 12;
    private static final int PASSWORD_MAX = 72;

    private final AppUserRepository appUserRepository;
    private final RoleRepository roleRepository;
    private final UserStatusRepository userStatusRepository;
    private final UserHistoryRepository userHistoryRepository;
    private final PasswordEncoder passwordEncoder;
    private final UserSessions userSessions;

    @Transactional(readOnly = true)
    public List<Role> findRoles() {
        return roleRepository.findAllByOrderByRoleLevelDesc();
    }

    /** Role preselected when registering: the least privileged one. */
    @Transactional(readOnly = true)
    public Integer defaultRoleId() {
        return roleRepository.findByCode(Role.MEMBER).map(Role::getIdRole).orElse(null);
    }

    @Transactional(readOnly = true)
    public List<UserStatus> findStatuses() {
        return userStatusRepository.findAllByOrderByIdUserStatusAsc();
    }

    /** Status preselected when registering: Active. */
    @Transactional(readOnly = true)
    public Integer defaultStatusId() {
        return userStatusRepository.findByCode(UserStatus.ACTIVE).map(UserStatus::getIdUserStatus).orElse(null);
    }

    /**
     * One page of the users whose name contains the first text OR whose email contains the second one
     * (a blank text is ignored; both blank = every user), with the given status (null = any).
     */
    @Transactional(readOnly = true)
    public Page<AppUser> findPage(String name, String email, Integer statusId, int page) {
        String namePattern = PageSupport.containsPattern(name);
        String emailPattern = PageSupport.containsPattern(email);
        return PageSupport.query(page, LIST_PAGE_SIZE,
                pageable -> appUserRepository.search(namePattern, emailPattern, statusId, pageable));
    }

    /** One page of the history of a user, newest first. */
    @Transactional(readOnly = true)
    public Page<UserHistory> findHistoryPage(Integer idUser, int page) {
        return PageSupport.query(page, HISTORY_PAGE_SIZE,
                pageable -> userHistoryRepository.findByUser_IdUserOrderByDateAddDescIdUserHistoryDesc(idUser, pageable));
    }

    @Transactional(readOnly = true)
    public UserFormDto findForm(Integer idUser) {
        AppUser user = appUserRepository.findWithRoleByIdUser(idUser)
                .orElseThrow(() -> new NotFoundException("User"));
        UserFormDto form = new UserFormDto();
        form.setIdUser(user.getIdUser());
        form.setName(user.getName());
        form.setEmail(user.getEmail());
        form.setRoleId(user.getRole().getIdRole());
        form.setStatusId(user.getUserStatus().getIdUserStatus());
        return form;
    }

    /** Registers a new user, or updates an existing one when the form carries an id. */
    @Transactional
    public AppUser save(UserFormDto form, Integer actorId) {
        return form.isCreation() ? register(form, actorId) : update(form, actorId);
    }

    private AppUser register(UserFormDto form, Integer actorId) {
        String email = form.getEmail().trim().toLowerCase();
        if (appUserRepository.existsByEmail(email)) {
            throw emailUsed(email);
        }
        UserStatus status = findStatus(form.getStatusId());

        AppUser user = new AppUser();
        user.setName(form.getName().trim());
        user.setEmail(email);
        user.setPassword(passwordEncoder.encode(form.getPassword()));
        user.setRole(findRole(form.getRoleId()));
        user.setUserStatus(status);
        AppUser saved = persist(user, email);

        writeHistory(saved, status, actorId, blankToDefault(form.getNote(), "Registered"));
        return saved;
    }

    private AppUser update(UserFormDto form, Integer actorId) {
        AppUser user = appUserRepository.findWithRoleByIdUser(form.getIdUser())
                .orElseThrow(() -> new NotFoundException("User"));
        String email = form.getEmail().trim().toLowerCase();
        if (appUserRepository.existsByEmailAndIdUserNot(email, user.getIdUser())) {
            throw emailUsed(email);
        }

        Role role = findRole(form.getRoleId());
        UserStatus status = findStatus(form.getStatusId());
        boolean ownAccount = user.getIdUser().equals(actorId);
        boolean statusChanged = !user.getUserStatus().getIdUserStatus().equals(status.getIdUserStatus());
        boolean roleChanged = !user.getRole().getIdRole().equals(role.getIdRole());
        if (ownAccount && roleChanged) {
            throw new FieldException("roleId", "Your own role cannot be changed: another administrator must do it.");
        }
        if (ownAccount && statusChanged) {
            throw new FieldException("statusId",
                    "Your own status cannot be changed: another administrator must do it.");
        }

        user.setName(form.getName().trim());
        user.setEmail(email);
        user.setRole(role);
        user.setUserStatus(status);
        AppUser saved = persist(user, email);

        if (statusChanged) {
            writeHistory(saved, status, actorId, blankToDefault(form.getNote(), null));
        }
        if (roleChanged || statusChanged) {
            userSessions.expire(saved.getIdUser());
        }
        return saved;
    }

    /** User list button: an ACTIVE user becomes INACTIVE and the other way round. Never your own account. */
    @Transactional
    public AppUser switchStatus(Integer idUser, Integer actorId) {
        if (idUser.equals(actorId)) {
            throw new BusinessException("Your own status cannot be changed: another administrator must do it.");
        }
        AppUser user = appUserRepository.findWithRoleByIdUser(idUser)
                .orElseThrow(() -> new NotFoundException("User"));
        String code = UserStatus.ACTIVE.equals(user.getUserStatus().getCode()) ? UserStatus.INACTIVE : UserStatus.ACTIVE;
        UserStatus status = userStatusRepository.findByCode(code)
                .orElseThrow(() -> new IllegalStateException("User status not found: " + code));
        user.setUserStatus(status);
        writeHistory(user, status, actorId, null);
        userSessions.expire(idUser);
        return user;
    }

    /** The logged-in user changes their own password (the current one must be given); their other sessions close. */
    @Transactional
    public void changePassword(Integer idUser, String currentPassword, String newPassword, String confirmPassword) {
        AppUser user = appUserRepository.findById(idUser)
                .orElseThrow(() -> new NotFoundException("User"));
        if (currentPassword == null || !passwordEncoder.matches(currentPassword, user.getPassword())) {
            throw new BusinessException(
                    "The password cannot be changed: the current password is incorrect. Type it again.");
        }
        checkNewPassword(newPassword, confirmPassword);
        user.setPassword(passwordEncoder.encode(newPassword));
        userSessions.expire(idUser);
    }

    /** Rules of a new password (registration and change): 12 to 72 characters, typed twice. */
    public static void checkNewPassword(String password, String confirmPassword) {
        if (password == null || password.isBlank()) {
            throw new BusinessException("Password is required.");
        }
        if (password.length() < PASSWORD_MIN || password.length() > PASSWORD_MAX) {
            throw new BusinessException(
                    "Password must have between " + PASSWORD_MIN + " and " + PASSWORD_MAX + " characters.");
        }
        if (!password.equals(confirmPassword)) {
            throw new BusinessException("Password confirmation must be the same as the password.");
        }
    }

    private void writeHistory(AppUser user, UserStatus status, Integer actorId, String note) {
        UserHistory entry = new UserHistory();
        entry.setUser(user);
        entry.setUserStatus(status);
        entry.setChangedBy(appUserRepository.getReferenceById(actorId));
        entry.setNote(note);
        userHistoryRepository.save(entry);
    }

    private static String blankToDefault(String text, String fallback) {
        return text == null || text.isBlank() ? fallback : text.trim();
    }

    private Role findRole(Integer idRole) {
        return roleRepository.findById(idRole)
                .orElseThrow(() -> new FieldException("roleId", "Role not found: choose a role in the list."));
    }

    private UserStatus findStatus(Integer idStatus) {
        return userStatusRepository.findById(idStatus)
                .orElseThrow(() -> new FieldException("statusId", "Status not found: choose a status in the list."));
    }

    /** Two accounts never share an email: shown under the Email field. */
    private static FieldException emailUsed(String email) {
        return new FieldException("email", "Email " + email + " cannot be used: another account already uses it.");
    }

    private AppUser persist(AppUser user, String email) {
        try {
            return appUserRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            throw emailUsed(email);
        }
    }
}
