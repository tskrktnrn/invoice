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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Application accounts. Who may sign in, and with which role, is decided in Microsoft Entra ID (app roles of the
 * application); the account only follows it:
 * <ul>
 *   <li>An account is created at the first sign-in of a person, ACTIVE; its name, email and role are updated from
 *       Entra ID at each sign-in (signIn). Nobody creates an account or changes a role in the application.</li>
 *   <li>The status is the only thing an administrator changes (Users screen, administrators only, enforced by Spring
 *       Security on the controller): an INACTIVE account cannot sign in, even with a role in Entra ID.</li>
 *   <li>Every status given to a user, at creation and at each change, is written to the history of the user, with who
 *       did it (none: the system) and an optional note.</li>
 *   <li>A user is never deleted: setting the status to INACTIVE is the way to retire an account.</li>
 *   <li>An administrator cannot change their own status: so they cannot lock themselves out.</li>
 *   <li>A change of status, or a new role at sign-in, closes the other open sessions of the user: it applies at once.
 *   </li>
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
    private final UserSessions userSessions;

    @Transactional(readOnly = true)
    public List<UserStatus> findStatuses() {
        return userStatusRepository.findAllByOrderByIdUserStatusAsc();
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

    /** A user with its role and status, shown read-only above the form. */
    @Transactional(readOnly = true)
    public AppUser findUser(Integer idUser) {
        return appUserRepository.findWithRoleByIdUser(idUser).orElseThrow(() -> new NotFoundException("User"));
    }

    @Transactional(readOnly = true)
    public UserFormDto findForm(Integer idUser) {
        UserFormDto form = new UserFormDto();
        form.setIdUser(idUser);
        form.setStatusId(findUser(idUser).getUserStatus().getIdUserStatus());
        return form;
    }

    /** Edit form: the status, with an optional note written to the history. Never your own account. */
    @Transactional
    public AppUser updateStatus(UserFormDto form, Integer actorId) {
        AppUser user = findUser(form.getIdUser());
        UserStatus status = findStatus(form.getStatusId());
        if (user.getUserStatus().getIdUserStatus().equals(status.getIdUserStatus())) {
            return user;
        }
        if (user.getIdUser().equals(actorId)) {
            throw new FieldException("statusId",
                    "Your own status cannot be changed: another administrator must do it.");
        }
        user.setUserStatus(status);
        writeHistory(user, status, actorId, blankToDefault(form.getNote(), null));
        userSessions.expire(user.getIdUser());
        return user;
    }

    /** User list button: an ACTIVE user becomes INACTIVE and the other way round. Never your own account. */
    @Transactional
    public AppUser switchStatus(Integer idUser, Integer actorId) {
        if (idUser.equals(actorId)) {
            throw new BusinessException("Your own status cannot be changed: another administrator must do it.");
        }
        AppUser user = findUser(idUser);
        String code = UserStatus.ACTIVE.equals(user.getUserStatus().getCode()) ? UserStatus.INACTIVE : UserStatus.ACTIVE;
        UserStatus status = userStatusRepository.findByCode(code)
                .orElseThrow(() -> new IllegalStateException("User status not found: " + code));
        user.setUserStatus(status);
        writeHistory(user, status, actorId, null);
        userSessions.expire(idUser);
        return user;
    }

    /**
     * Sign-in with Entra ID (EntraUserService), the identity already checked: the account linked to the Entra ID
     * object id; at the first sign-in, the account of the same email not linked yet (created before Entra ID), or else
     * a new ACTIVE account. Name, email and role become those of Entra ID. The status is returned as it is: the caller
     * refuses an INACTIVE account. Role and status are loaded (the caller reads them outside the transaction).
     *
     * @throws BusinessException when the email belongs to another account, linked to another Entra ID object id
     */
    @Transactional
    public AppUser signIn(String objectId, String email, String name, String roleCode) {
        Role role = roleRepository.findByCode(roleCode)
                .orElseThrow(() -> new IllegalStateException("Role not found: " + roleCode));
        AppUser user = appUserRepository.findByEntraObjectId(objectId)
                .or(() -> appUserRepository.findByEmailAndEntraObjectIdIsNull(email))
                .orElse(null);
        if (user == null) {
            UserStatus active = userStatusRepository.findByCode(UserStatus.ACTIVE)
                    .orElseThrow(() -> new IllegalStateException("User status not found: " + UserStatus.ACTIVE));
            user = new AppUser();
            user.setUserStatus(active);
            fill(user, objectId, email, name, role);
            AppUser created = persist(user, email);
            writeHistory(created, active, null, "Created at the first sign-in");
            return created;
        }
        boolean roleChanged = !user.getRole().getIdRole().equals(role.getIdRole());
        fill(user, objectId, email, name, role);
        AppUser saved = persist(user, email);
        if (roleChanged) {
            userSessions.expire(saved.getIdUser());
        }
        return saved;
    }

    private static void fill(AppUser user, String objectId, String email, String name, Role role) {
        user.setEntraObjectId(objectId);
        user.setEmail(email);
        user.setName(name);
        user.setRole(role);
    }

    /** One row of the history of the user; no actor = the system (first sign-in). */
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

    private UserStatus findStatus(Integer idStatus) {
        return userStatusRepository.findById(idStatus)
                .orElseThrow(() -> new FieldException("statusId", "Status not found: choose a status in the list."));
    }

    /** Two accounts never share an email (UQ_user_email), nor an Entra ID object id. */
    private AppUser persist(AppUser user, String email) {
        try {
            return appUserRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            throw new BusinessException(
                    "Email " + email + " cannot be used: another account already uses it.", e);
        }
    }
}
