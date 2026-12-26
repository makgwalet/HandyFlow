package za.co.handyflow.platform.identity.api;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import za.co.handyflow.platform.WebMvcTestSecuritySupport;
import za.co.handyflow.platform.identity.application.internal.AccountSecurity;
import za.co.handyflow.platform.identity.application.internal.AuthService;
import za.co.handyflow.platform.identity.dto.response.AuthResponse;
import za.co.handyflow.platform.identity.mfa.MfaService;
import za.co.handyflow.platform.identity.onboarding.Checklist;
import za.co.handyflow.platform.identity.onboarding.LegalDocuments;
import za.co.handyflow.platform.identity.onboarding.MarketingConsents;
import za.co.handyflow.platform.identity.onboarding.Registration;
import za.co.handyflow.platform.identity.people.PeopleImports;
import za.co.handyflow.platform.identity.verified.VerifiedEmail;
import za.co.handyflow.platform.identity.verified.VerifiedEmailPaths;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({SessionController.class, CompanySetupController.class, LegalController.class, MyAccountController.class, PeopleImportController.class})
@Import(WebMvcTestSecuritySupport.class)
class SignUpControllersTest {

    static final UUID TENANT = UUID.randomUUID(), ME = UUID.randomUUID();
    static final AuthResponse SESSION = new AuthResponse("jwt", "Bearer", 900, ME, TENANT, "t@example.com", "Thandi", "M", Set.of("USER_INVITE"), "PILOT");
    static final String FORM = """
            {"fullName":"Thandi Mokoena","email":"t@example.com","password":"a long password","businessName":"Zeta","businessType":"FUEL","sizeBand":"1","moduleKeys":["fuel"],"acceptedDocuments":["%s"]%s}""";

    @Autowired MockMvc mvc;
    @MockitoBean AuthService auth;
    @MockitoBean SessionCookies cookies;
    @MockitoBean Registration registration;
    @MockitoBean Checklist checklist;
    @MockitoBean LegalDocuments legal;
    @MockitoBean MarketingConsents marketing;
    @MockitoBean AccountSecurity security;
    @MockitoBean PeopleImports imports;
    @MockitoBean VerifiedEmail verified;

    @Autowired za.co.handyflow.platform.shared.RateLimiter rateLimiter;   // a mock from WebMvcTestSecuritySupport

    @BeforeEach void who() { when(rateLimiter.tryConsume(anyString(), org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyLong())).thenReturn(true); TenantContext.setTenantId(TENANT.toString()); TenantContext.setUserId(ME.toString()); }

    @AfterEach void clear() { TenantContext.clear(); }

    private org.springframework.test.web.servlet.ResultActions send(String path, String body) throws Exception { return mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body)); }

    @Test @DisplayName("Signing up answers 201 with the session and the checklist, and gives the browser its cookie")
    void signUp() throws Exception {
        when(registration.register(any(), any())).thenReturn(new Registration.Registered(SESSION, new Checklist.View("1", List.of(), 0, 0)));
        send("/api/v1/onboarding/registrations", FORM.formatted(UUID.randomUUID(), "")).andExpect(status().isCreated()).andExpect(jsonPath("$.data.session.accessToken").value("jwt")).andExpect(jsonPath("$.data.checklist.sizeBand").value("1"))
                .andExpect(header().string("Cache-Control", "no-store"));
        verify(cookies).start(eq(SESSION), any(), any());
    }

    @Test @DisplayName("A form without the documents or with a short password goes no further")
    void incomplete() throws Exception {
        send("/api/v1/onboarding/registrations", FORM.formatted(UUID.randomUUID(), "").replaceAll(",\"acceptedDocuments\":\\[[^]]*]", "")).andExpect(status().is4xxClientError());
        send("/api/v1/onboarding/registrations", FORM.formatted(UUID.randomUUID(), "").replace("a long password", "short")).andExpect(status().is4xxClientError());
        verify(registration, never()).register(any(), any());
    }

    @Test @DisplayName("Each answer of a sign-in says what comes next, and only a session gets a cookie")
    void signIn() throws Exception {
        String body = "{\"email\":\"t@example.com\",\"password\":\"x\"}";
        when(auth.signIn(anyString(), anyString(), any())).thenReturn(new AuthService.SignIn(null, MfaService.Kind.CODE, "secret", List.of()));
        send("/api/v1/auth/sessions", body).andExpect(status().isOk()).andExpect(jsonPath("$.data.next").value("MFA_REQUIRED")).andExpect(jsonPath("$.data.challengeId").value("secret")).andExpect(jsonPath("$.data.session").doesNotExist());
        when(auth.signIn(anyString(), anyString(), any())).thenReturn(new AuthService.SignIn(null, MfaService.Kind.SETUP, "secret", List.of()));
        send("/api/v1/auth/sessions", body).andExpect(jsonPath("$.data.next").value("MFA_SETUP_REQUIRED"));
        when(auth.signIn(anyString(), anyString(), any())).thenReturn(new AuthService.SignIn(null, null, null, List.of(new AuthService.Company("a", "A"), new AuthService.Company("b", "B"))));
        send("/api/v1/auth/sessions", body).andExpect(jsonPath("$.data.next").value("CHOOSE_COMPANY")).andExpect(jsonPath("$.data.companies[1].slug").value("b"));
        verify(cookies, never()).start(any(), any(), any());
        when(auth.signInWithCode("secret", "123456")).thenReturn(SESSION);
        send("/api/v1/auth/sessions/mfa", "{\"challengeId\":\"secret\",\"code\":\"123456\"}").andExpect(status().isOk()).andExpect(jsonPath("$.data.accessToken").value("jwt"));
        verify(cookies).replace(any(), eq(SESSION), any(), any());
    }

    @Test @WithMockUser(authorities = "USER_READ") @DisplayName("The checklist, the import and a reset need their rights")
    void rights() throws Exception {
        mvc.perform(get("/api/v1/onboarding/checklist")).andExpect(status().isForbidden());
        mvc.perform(patch("/api/v1/onboarding/checklist").contentType(MediaType.APPLICATION_JSON).content("{\"item\":\"LOGO\",\"state\":\"DONE\"}")).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/people/imports")).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/people/imports/{id}/start", UUID.randomUUID())).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/identity/users/{id}/two-step/reset", UUID.randomUUID())).andExpect(status().isForbidden());
    }

    @Test @WithMockUser(authorities = "USER_INVITE") @DisplayName("A file is only checked unless the caller says otherwise; another company's import is 404")
    void imports() throws Exception {
        PeopleImports.Job job = new PeopleImports.Job(UUID.randomUUID(), "p.csv", "CHECKED", null, 1, 1, 0, 0, 0, null, java.time.Instant.now(), null, List.of());
        when(imports.check(any(), any(), any(), any(), any())).thenReturn(job);
        mvc.perform(multipart("/api/v1/people/imports").file(new MockMultipartFile("file", "p.csv", "text/csv", "x".getBytes()))).andExpect(status().isCreated()).andExpect(jsonPath("$.data.status").value("CHECKED"));
        verify(imports, never()).start(any(), any(), any());
        mvc.perform(multipart("/api/v1/people/imports").file(new MockMultipartFile("file", "p.csv", "text/csv", "x".getBytes())).param("dryRun", "false")).andExpect(status().isCreated());
        verify(imports).start(TENANT, ME, job.id());
        when(imports.get(any(), any())).thenThrow(new HandyFlowException("Import not found", HttpStatus.NOT_FOUND, "NOT_FOUND"));
        mvc.perform(get("/api/v1/people/imports/{id}", UUID.randomUUID())).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/people/imports/template")).andExpect(status().isOk()).andExpect(header().string("Content-Disposition", "attachment; filename=\"people-template.csv\""));
    }

    @Test @DisplayName("An unverified address is stopped before the request reaches a controller; a support session and other requests are not")
    void gate() {
        @SuppressWarnings("unchecked") org.springframework.beans.factory.ObjectProvider<VerifiedEmail> provider = org.mockito.Mockito.mock(org.springframework.beans.factory.ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(verified);
        doThrow(new HandyFlowException("Confirm your email address", HttpStatus.CONFLICT, "EMAIL_NOT_VERIFIED")).when(verified).require(TENANT, ME, VerifiedEmailPaths.Action.INVITE);
        var registry = new org.springframework.web.servlet.config.annotation.InterceptorRegistry() { List<Object> all() { return getInterceptors(); } };
        new za.co.handyflow.platform.identity.verified.VerifiedEmailWebConfig(provider).addInterceptors(registry);
        var gate = ((org.springframework.web.servlet.handler.MappedInterceptor) registry.all().get(0)).getInterceptor();
        var invite = new org.springframework.mock.web.MockHttpServletRequest("POST", "/api/v1/identity/users/invite");
        org.junit.jupiter.api.Assertions.assertThrows(HandyFlowException.class, () -> gate.preHandle(invite, null, this));
        org.junit.jupiter.api.Assertions.assertDoesNotThrow(() -> gate.preHandle(new org.springframework.mock.web.MockHttpServletRequest("POST", "/api/v1/crm/customers"), null, this));
        TenantContext.setImpersonation(true);
        org.junit.jupiter.api.Assertions.assertDoesNotThrow(() -> gate.preHandle(invite, null, this));
    }

    @Test @WithMockUser @DisplayName("Accepting is for the person in the token")
    void accepting() throws Exception {
        UUID doc = UUID.randomUUID();
        send("/api/v1/legal/acceptances", "{\"documentIds\":[\"" + doc + "\"]}").andExpect(status().isOk());
        verify(legal).accept(eq(TENANT), eq(ME), eq(List.of(doc)), eq(LegalDocuments.Source.PROMPT), any());
        send("/api/v1/legal/acceptances", "{\"documentIds\":[]}").andExpect(status().is4xxClientError());
    }

    @Test @DisplayName("Switching company and the list of companies are for someone who is signed in")
    void companiesNeedASession() throws Exception {
        send("/api/v1/auth/sessions/switch", "{\"membershipId\":\"" + UUID.randomUUID() + "\"}").andExpect(status().is4xxClientError());
        mvc.perform(get("/api/v1/identity/me/companies")).andExpect(status().is4xxClientError());
        verify(auth, never()).switchTo(any(), any());
    }

    @Test @WithMockUser @DisplayName("Switching starts from the person in the token, ends the old session, and answers 404 for a company of somebody else")
    void switching() throws Exception {
        UUID other = UUID.randomUUID(), strange = UUID.randomUUID();
        when(auth.switchTo(ME, other)).thenReturn(new AuthService.SignIn(SESSION, null, null, List.of()));
        when(auth.switchTo(ME, strange)).thenThrow(new HandyFlowException("Company not found", HttpStatus.NOT_FOUND, "NOT_FOUND"));
        send("/api/v1/auth/sessions/switch", "{\"membershipId\":\"" + other + "\"}").andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store")).andExpect(jsonPath("$.data.next").value("SIGNED_IN"));
        verify(cookies).replace(any(), eq(SESSION), any(), any());
        send("/api/v1/auth/sessions/switch", "{\"membershipId\":\"" + strange + "\"}").andExpect(status().isNotFound());
        send("/api/v1/auth/sessions/switch", "{}").andExpect(status().is4xxClientError());
    }
}
