package sa.datamine.invoice.config;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import sa.datamine.invoice.controller.AuthController;
import sa.datamine.invoice.controller.UserController;
import sa.datamine.invoice.dto.UserFormDto;
import sa.datamine.invoice.entity.AppUser;
import sa.datamine.invoice.entity.Role;
import sa.datamine.invoice.security.CustomUserDetails;
import sa.datamine.invoice.security.EntraUserService;
import sa.datamine.invoice.service.AppUserService;
import sa.datamine.invoice.service.AuditService;

/** Sign-in with Entra ID and access rules, without database nor Microsoft (SecurityConfig). */
@WebMvcTest(controllers = {AuthController.class, UserController.class})
@Import(SecurityConfig.class)
@TestPropertySource(properties = {
        "invoice.entra.tenant-id=tenant-1",
        "invoice.entra.client-id=client-1",
        "invoice.entra.client-secret=test-only"
})
class SecurityConfigTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private AppUserService appUserService;

    @MockitoBean
    private EntraUserService entraUserService;

    @MockitoBean
    private AuditService auditService;

    @Test
    void loginPageOffersMicrosoftOnly() throws Exception {
        mvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(
                        containsString("href=\"/oauth2/authorization/entra\""),
                        containsString("Log in with Microsoft"))));
    }

    @Test
    void pagesAskForALogin() throws Exception {
        mvc.perform(get("/dashboard")).andExpect(redirectedUrl("/login"));
    }

    @Test
    void loginGoesToMicrosoftOfTheTenantWithPkce() throws Exception {
        mvc.perform(get("/oauth2/authorization/entra"))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", allOf(
                        startsWith("https://login.microsoftonline.com/tenant-1/oauth2/v2.0/authorize?"),
                        containsString("client_id=client-1"),
                        containsString("scope=openid%20profile%20email"),
                        containsString("code_challenge_method=S256"),
                        containsString("redirect_uri=http://localhost/login/oauth2/code/entra"))));
    }

    @Test
    void membersCannotOpenTheAdministratorPages() throws Exception {
        mvc.perform(get("/users").with(oidcLogin().authorities(new SimpleGrantedAuthority("ROLE_MEMBER"))))
                .andExpect(status().isForbidden());
        mvc.perform(get("/audit-logs").with(oidcLogin().authorities(new SimpleGrantedAuthority("ROLE_MEMBER"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void administratorsOpenTheUserListWithoutNewUserButton() throws Exception {
        when(appUserService.findPage(any(), any(), any(), anyInt())).thenReturn(Page.empty());
        when(appUserService.findStatuses()).thenReturn(List.of());

        mvc.perform(get("/users").with(authentication(signedIn(Role.ADMINISTRATOR))))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("A user appears here at their first log in.")))
                .andExpect(content().string(not(containsString("/users/new"))));
    }

    @Test
    void administratorsSeeNameEmailAndRoleReadOnlyAndChangeOnlyTheStatus() throws Exception {
        UserFormDto form = new UserFormDto();
        form.setIdUser(2);
        form.setStatusId(1);
        AppUser member = account(2, Role.MEMBER);
        member.setName("Jane Doe");
        member.getRole().setValue("Member");
        when(appUserService.findForm(2)).thenReturn(form);
        when(appUserService.findUser(2)).thenReturn(member);
        when(appUserService.findStatuses()).thenReturn(List.of());
        when(appUserService.findHistoryPage(2, 0)).thenReturn(Page.empty());

        mvc.perform(get("/users/edit/2").with(authentication(signedIn(Role.ADMINISTRATOR))))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(
                        containsString("value=\"Jane Doe\""),
                        containsString("value=\"Member\""),
                        containsString("Given in Microsoft Entra ID."),
                        not(containsString("password")))));
    }

    /** What EntraUserService gives after a sign-in: the application account with its role. */
    private static OAuth2AuthenticationToken signedIn(String roleCode) {
        AppUser account = account(1, roleCode);
        OidcIdToken token = new OidcIdToken("token", Instant.now(), Instant.now().plusSeconds(60),
                Map.of("sub", "subject"));
        CustomUserDetails user = new CustomUserDetails(account, new DefaultOidcUser(List.of(), token));
        return new OAuth2AuthenticationToken(user, user.getAuthorities(), "entra");
    }

    private static AppUser account(int id, String roleCode) {
        Role role = new Role();
        role.setCode(roleCode);
        AppUser account = new AppUser();
        account.setIdUser(id);
        account.setEmail("user" + id + "@company.com");
        account.setName("User " + id);
        account.setRole(role);
        return account;
    }
}
