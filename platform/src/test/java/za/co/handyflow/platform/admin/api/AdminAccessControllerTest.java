package za.co.handyflow.platform.admin.api;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import za.co.handyflow.platform.WebMvcTestSecuritySupport;
import za.co.handyflow.platform.admin.application.internal.*;
import za.co.handyflow.platform.admin.application.internal.AdminTokenService.Session;
import za.co.handyflow.platform.admin.application.internal.AdminTokenService.State;
import za.co.handyflow.platform.admin.dto.AdminLoginResponse;
import za.co.handyflow.platform.admin.dto.AdminTotpSetupResponse;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.RateLimiter;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** The real AdminJwtFilter and method security in front of the sign-in and admin controllers; only the token reader and the services are mocks. */
@WebMvcTest({AdminAuthController.class, AdminController.class, AdminPricingController.class})
@Import(WebMvcTestSecuritySupport.class)
class AdminAccessControllerTest {

    static final UUID ID = UUID.fromString("33333333-3333-4333-8333-333333333333");
    static final String AUTH = "/api/v1/admin/auth", PRICE = "/api/v1/admin/billing/modules/pricing";
    static final String PRICE_BODY = "{\"moduleKey\":\"fleet\",\"newPrice\":100}";

    @Autowired MockMvc mvc;
    @Autowired AdminTokenService tokens;
    @Autowired RateLimiter rateLimiter;
    @MockitoBean AdminAuthService auth;
    @MockitoBean AdminService adminService;
    @MockitoBean AdminReportingService reporting;
    @MockitoBean AdminTenantDiagnosticService diagnostics;
    @MockitoBean ModuleTierService tiers;
    @MockitoBean PriceProposals prices;
    @MockitoBean AdminStaff staff;

    @BeforeEach void sessions() {
        when(rateLimiter.tryConsume(anyString(), anyInt(), anyLong())).thenReturn(true);
        when(tokens.read(anyString())).thenReturn(Optional.empty());
        session("partial", State.PARTIAL, null);
        session("change", State.PASSWORD_CHANGE, null);
        for (String role : new String[]{"SUPERADMIN", "SUPPORT", "FINANCE", "COMMERCIAL", "SECURITY", "READ_ONLY"}) session(role, State.AUTHENTICATED, role);
    }

    private void session(String token, State state, String role) {
        when(tokens.read(token)).thenReturn(Optional.of(new Session(ID, state, role, "a@handyflow.co.za", "A")));
    }

    private static MockHttpServletRequestBuilder as(String token, MockHttpServletRequestBuilder r) {
        return r.header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON);
    }

    @Test @DisplayName("Two-factor setup without a token is 401, and naming an admin in the address does not help")
    void setupWithoutAToken() throws Exception {
        mvc.perform(post(AUTH + "/totp/setup")).andExpect(status().isUnauthorized());
        mvc.perform(post(AUTH + "/totp/setup").param("adminId", ID.toString())).andExpect(status().isUnauthorized());
        mvc.perform(post(AUTH + "/totp/confirm").param("adminId", ID.toString()).contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"123456\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(as("a-company-token", post(AUTH + "/totp/setup"))).andExpect(status().isUnauthorized());
        verifyNoInteractions(auth);
    }

    @Test @DisplayName("Setup works for the admin in the partial token, whoever the request names")
    void setupUsesTheAdminInTheToken() throws Exception {
        when(auth.setupTotp(ID)).thenReturn(new AdminTotpSetupResponse("SECRET", "otpauth://x"));
        mvc.perform(as("partial", post(AUTH + "/totp/setup")).param("adminId", UUID.randomUUID().toString())).andExpect(status().isOk());
        verify(auth).setupTotp(ID);
    }

    @Test @DisplayName("Setup when two-factor is already on is refused")
    void setupWhenOn() throws Exception {
        when(auth.setupTotp(ID)).thenThrow(new HandyFlowException("on", HttpStatus.CONFLICT, "TOTP_ALREADY_ENABLED"));
        mvc.perform(as("partial", post(AUTH + "/totp/setup"))).andExpect(status().isConflict());
    }

    @Test @DisplayName("An unfinished sign-in opens nothing else")
    void stepTokensOpenOnlyTheirStep() throws Exception {
        for (String t : new String[]{"partial", "change"}) {
            mvc.perform(as(t, get("/api/v1/admin/dashboard"))).andExpect(status().isForbidden());
            mvc.perform(as(t, put(PRICE)).content(PRICE_BODY)).andExpect(status().isForbidden());
            mvc.perform(as(t, post(AUTH + "/impersonate")).content("{}")).andExpect(status().isForbidden());
        }
        mvc.perform(as("partial", post(AUTH + "/password")).content("{\"newPassword\":\"nine purple tractors\"}")).andExpect(status().isForbidden());
        mvc.perform(as("change", post(AUTH + "/totp/setup"))).andExpect(status().isForbidden());
        mvc.perform(as("SUPERADMIN", post(AUTH + "/totp/setup"))).andExpect(status().isForbidden());
        verifyNoInteractions(auth, adminService);
    }

    @Test @DisplayName("SUPPORT, FINANCE and READ_ONLY cannot change prices; the platform owner can")
    void onlyTheOwnerChangesPrices() throws Exception {
        for (String role : new String[]{"SUPPORT", "FINANCE", "READ_ONLY"}) {
            mvc.perform(as(role, put(PRICE)).content(PRICE_BODY)).andExpect(status().isForbidden());
            mvc.perform(as(role, post("/api/v1/admin/pricing/modules/fleet/prices")).content("{}")).andExpect(status().isForbidden());
            mvc.perform(as(role, post("/api/v1/admin/pricing/prices/" + ID + "/approve"))).andExpect(status().isForbidden());
        }
        verifyNoInteractions(adminService, tiers, prices);
        mvc.perform(as("SUPERADMIN", put(PRICE)).content(PRICE_BODY)).andExpect(status().is2xxSuccessful());
        verify(prices).propose(eq(ID), any(), eq("fleet"), any(), any());
        verify(prices, never()).approve(any(), any(), any());
    }

    @Test @DisplayName("COMMERCIAL proposes a price and cannot approve one")
    void commercialProposes() throws Exception {
        mvc.perform(as("COMMERCIAL", put(PRICE)).content(PRICE_BODY)).andExpect(status().is2xxSuccessful());
        mvc.perform(as("COMMERCIAL", post(PRICE + "/proposals/" + ID + "/approve"))).andExpect(status().isForbidden());
        mvc.perform(as("COMMERCIAL", post("/api/v1/admin/pricing/prices/" + ID + "/approve"))).andExpect(status().isForbidden());
        verify(prices, never()).approve(any(), any(), any());
        mvc.perform(as("SUPERADMIN", post(PRICE + "/proposals/" + ID + "/approve"))).andExpect(status().isOk());
        verify(prices).approve(eq(ID), any(), eq(ID));
    }

    @Test @DisplayName("The old way into a company is closed for everybody")
    void theOldWayInIsClosed() throws Exception {
        mvc.perform(as("SUPERADMIN", post(AUTH + "/impersonate")).content("{\"tenantId\":\"" + ID + "\",\"reason\":\"x\"}")).andExpect(status().isGone()).andExpect(jsonPath("$.errorCode").value("USE_SUPPORT_SESSION"));
    }

    @Test @DisplayName("SUPPORT can still read companies, but only the owner resets two-factor")
    void supportReads() throws Exception {
        mvc.perform(as("SUPPORT", get("/api/v1/admin/tenants"))).andExpect(status().isOk());
        String reset = "/api/v1/admin/admin-staff/" + UUID.randomUUID() + "/totp/reset", why = "{\"reason\":\"Lost phone, verified by call\"}";
        mvc.perform(as("SUPPORT", post(reset)).content(why)).andExpect(status().isForbidden());
        mvc.perform(as("SUPERADMIN", post(reset)).content(why)).andExpect(status().isOk());
        mvc.perform(as("SUPERADMIN", post(reset)).content("{\"reason\":\"\"}")).andExpect(status().isBadRequest());
    }

    @Test @DisplayName("The password step answers with no admin id or name")
    void loginSaysNothingAboutTheAccount() throws Exception {
        when(auth.login(any(), any())).thenReturn(AdminLoginResponse.step("t", "TOTP_REQUIRED", Instant.now()));
        mvc.perform(post(AUTH + "/login").contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"a@handyflow.co.za\",\"password\":\"x\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.state").value("TOTP_REQUIRED"))
                .andExpect(jsonPath("$.data.adminId").doesNotExist()).andExpect(jsonPath("$.data.fullName").doesNotExist());
    }

    @Test @DisplayName("Every sign-in route is rate limited")
    void rateLimited() throws Exception {
        when(rateLimiter.tryConsume(startsWith("admin:"), anyInt(), anyLong())).thenReturn(false);
        for (String p : new String[]{"/login", "/verify-totp", "/totp/setup", "/totp/confirm", "/password"}) {
            mvc.perform(post(AUTH + p)).andExpect(status().isTooManyRequests());
        }
    }
}
