package sa.datamine.invoice.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;

import sa.datamine.invoice.entity.AppUser;
import sa.datamine.invoice.entity.Role;
import sa.datamine.invoice.entity.UserStatus;
import sa.datamine.invoice.exception.BusinessException;
import sa.datamine.invoice.service.AppUserService;

/** Sign-in rules of EntraUserService: role from the app roles, refusals, account of the identity. */
class EntraUserServiceTest {

    private static final String OID = "11111111-2222-3333-4444-555555555555";

    private final AppUserService appUserService = mock(AppUserService.class);
    private final EntraUserService service = new EntraUserService(appUserService);

    @Test
    void roleCodeIsTheHighestAppRoleOfTheApplication() {
        assertThat(EntraUserService.roleCode(List.of("MEMBER", "ADMINISTRATOR"))).isEqualTo(Role.ADMINISTRATOR);
        assertThat(EntraUserService.roleCode(List.of("MEMBER"))).isEqualTo(Role.MEMBER);
        assertThat(EntraUserService.roleCode(List.of("Administrator", "Other"))).isNull();
        assertThat(EntraUserService.roleCode(List.of())).isNull();
        assertThat(EntraUserService.roleCode(null)).isNull();
    }

    @Test
    void signInGivesTheAccountWithTheRoleOfEntraId() {
        when(appUserService.signIn(OID, "jane.doe@company.com", "Jane Doe", Role.ADMINISTRATOR))
                .thenReturn(account(Role.ADMINISTRATOR, UserStatus.ACTIVE));

        CustomUserDetails user = service.signIn(identity(Map.of(
                "email", " Jane.Doe@Company.com ", "name", "Jane Doe", "roles", List.of("ADMINISTRATOR"))));

        assertThat(user.getId()).isEqualTo(7);
        assertThat(user.getName()).isEqualTo("jane.doe@company.com");
        assertThat(user.getDisplayName()).isEqualTo("Jane Doe");
        assertThat(AuthorityUtils.authorityListToSet(user.getAuthorities())).containsExactly("ROLE_ADMINISTRATOR");
    }

    @Test
    void signInUsesTheSignInNameWhenThereIsNoEmailAndTheEmailWhenThereIsNoName() {
        when(appUserService.signIn(OID, "jane.doe@company.com", "jane.doe@company.com", Role.MEMBER))
                .thenReturn(account(Role.MEMBER, UserStatus.ACTIVE));

        service.signIn(identity(Map.of("preferred_username", "Jane.Doe@company.com", "roles", List.of("MEMBER"))));

        verify(appUserService).signIn(OID, "jane.doe@company.com", "jane.doe@company.com", Role.MEMBER);
    }

    @Test
    void signInWithoutRoleIsRefusedAndCreatesNoAccount() {
        assertRefused(identity(Map.of("email", "jane.doe@company.com")), EntraUserService.NO_ROLE);
        verify(appUserService, never()).signIn(any(), any(), any(), any());
    }

    @Test
    void signInOfAnInactiveAccountIsRefused() {
        when(appUserService.signIn(any(), any(), any(), any())).thenReturn(account(Role.MEMBER, UserStatus.INACTIVE));

        assertRefused(identity(Map.of("email", "jane.doe@company.com", "roles", List.of("MEMBER"))),
                EntraUserService.INACTIVE_ACCOUNT);
    }

    @Test
    void signInWithTheEmailOfAnotherAccountIsRefused() {
        when(appUserService.signIn(any(), any(), any(), any())).thenThrow(new BusinessException("Email used"));

        assertRefused(identity(Map.of("email", "jane.doe@company.com", "roles", List.of("MEMBER"))),
                EntraUserService.ACCOUNT_CONFLICT);
    }

    @Test
    void signInWithoutObjectIdIsRefused() {
        Map<String, Object> claims = new HashMap<>(Map.of("email", "jane.doe@company.com", "roles", List.of("MEMBER")));
        claims.put("oid", " ");

        assertRefused(identity(claims), EntraUserService.MISSING_CLAIM);
    }

    private void assertRefused(OidcUser identity, String code) {
        assertThatThrownBy(() -> service.signIn(identity))
                .isInstanceOfSatisfying(OAuth2AuthenticationException.class,
                        exception -> assertThat(exception.getError().getErrorCode()).isEqualTo(code));
    }

    /** An identity checked by Microsoft: sub and oid, plus the given claims (which may replace oid). */
    private static OidcUser identity(Map<String, Object> claims) {
        Map<String, Object> all = new HashMap<>(Map.of("sub", "subject", "oid", OID));
        all.putAll(claims);
        OidcIdToken token = new OidcIdToken("token", Instant.now(), Instant.now().plusSeconds(60), all);
        return new DefaultOidcUser(AuthorityUtils.NO_AUTHORITIES, token);
    }

    private static AppUser account(String roleCode, String statusCode) {
        Role role = new Role();
        role.setCode(roleCode);
        UserStatus status = new UserStatus();
        status.setCode(statusCode);
        AppUser user = new AppUser();
        user.setIdUser(7);
        user.setEmail("jane.doe@company.com");
        user.setName("Jane Doe");
        user.setRole(role);
        user.setUserStatus(status);
        return user;
    }
}
