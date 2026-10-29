package sa.datamine.invoice.service;

import java.util.List;
import java.util.NoSuchElementException;

import sa.datamine.invoice.dto.UserFormDto;
import sa.datamine.invoice.entity.AppUser;
import sa.datamine.invoice.entity.Role;
import sa.datamine.invoice.entity.UserHistory;
import sa.datamine.invoice.entity.UserStatus;
import sa.datamine.invoice.exception.EmailAlreadyUsedException;
import sa.datamine.invoice.repository.AppUserRepository;
import sa.datamine.invoice.repository.RoleRepository;
import sa.datamine.invoice.repository.SpreadsheetHistoryRepository;
import sa.datamine.invoice.repository.UserHistoryRepository;
import sa.datamine.invoice.repository.UserStatusRepository;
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
 *   <li>An administrator cannot delete their own account, nor change their own role or status:
 *       so at least one active administrator always remains.</li>
 *   <li>A user who appears in the history of a spreadsheet cannot be deleted (the history keeps who did what).</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class AppUserService {

    /** Rows per page of the user list. */
    public static final int LIST_PAGE_SIZE = 10;

    /** Rows per page of the history of a user. */
    public static final int HISTORY_PAGE_SIZE = 5;

    private final AppUserRepository appUserRepository;
    private final RoleRepository roleRepository;
    private final UserStatusRepository userStatusRepository;
    private final UserHistoryRepository userHistoryRepository;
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

    @Transactional(readOnly = true)
    public List<UserStatus> findStatuses() {
        return userStatusRepository.findAllByOrderByIdUserStatusAsc();
    }

    /** Status preselected when registering: Active. */
    @Transactional(readOnly = true)
    public Integer defaultStatusId() {
        return userStatusRepository.findByCode(UserStatus.ACTIVE).map(UserStatus::getIdUserStatus).orElse(null);
    }

    /** One page of users whose name or email contains the search text (empty search = every user). */
    @Transactional(readOnly = true)
    public Page<AppUser> findPage(String search, int page) {
        String text = search == null ? "" : search.trim();
        return PageSupport.query(page, LIST_PAGE_SIZE,
                pageable -> appUserRepository.findByNameContainingIgnoreCaseOrEmailContainingIgnoreCaseOrderByNameAsc(
                        text, text, pageable));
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
                .orElseThrow(() -> new NoSuchElementException("User not found"));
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
            throw new EmailAlreadyUsedException(email);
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
                .orElseThrow(() -> new NoSuchElementException("User not found"));
        String email = form.getEmail().trim().toLowerCase();
        if (appUserRepository.existsByEmailAndIdUserNot(email, user.getIdUser())) {
            throw new EmailAlreadyUsedException(email);
        }

        Role role = findRole(form.getRoleId());
        UserStatus status = findStatus(form.getStatusId());
        boolean ownAccount = user.getIdUser().equals(actorId);
        boolean statusChanged = !user.getUserStatus().getIdUserStatus().equals(status.getIdUserStatus());
        if (ownAccount && !user.getRole().getIdRole().equals(role.getIdRole())) {
            throw new IllegalArgumentException("You cannot change your own role.");
        }
        if (ownAccount && statusChanged) {
            throw new IllegalArgumentException("You cannot change your own status.");
        }

        user.setName(form.getName().trim());
        user.setEmail(email);
        user.setRole(role);
        user.setUserStatus(status);
        if (form.hasPassword()) {
            user.setPassword(passwordEncoder.encode(form.getPassword()));
        }
        AppUser saved = persist(user, email);

        if (statusChanged) {
            writeHistory(saved, status, actorId, blankToDefault(form.getNote(), null));
        }
        return saved;
    }

    /**
     * Deletes a user, unless it is the acting administrator or the user appears in the history of a spreadsheet.
     * The history of the status of the deleted user goes with it; the entries it wrote for others lose their author.
     */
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
        userHistoryRepository.deleteByUser_IdUser(idUser);
        userHistoryRepository.clearChangedBy(idUser);
        appUserRepository.delete(user);
        appUserRepository.flush();
    }

    private void writeHistory(AppUser user, UserStatus status, Integer actorId, String note) {
        UserHistory entry = new UserHistory();
        entry.setUser(user);
        entry.setUserStatus(status);
        entry.setChangedBy(actorId == null ? null : appUserRepository.getReferenceById(actorId));
        entry.setNote(note);
        userHistoryRepository.save(entry);
    }

    private static String blankToDefault(String text, String fallback) {
        return text == null || text.isBlank() ? fallback : text.trim();
    }

    private Role findRole(Integer idRole) {
        return roleRepository.findById(idRole)
                .orElseThrow(() -> new IllegalArgumentException("Unknown role"));
    }

    private UserStatus findStatus(Integer idStatus) {
        return userStatusRepository.findById(idStatus)
                .orElseThrow(() -> new IllegalArgumentException("Unknown status"));
    }

    private AppUser persist(AppUser user, String email) {
        try {
            return appUserRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            throw new EmailAlreadyUsedException(email);
        }
    }
}
