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
import za.co.handyflow.platform.admin.application.internal.AdminTokenService;
import za.co.handyflow.platform.admin.application.internal.AdminTokenService.Session;
import za.co.handyflow.platform.admin.application.internal.AdminTokenService.State;
import za.co.handyflow.platform.admin.application.internal.SupportSessions;
import za.co.handyflow.platform.privacy.api.PrivacyAdminController;
import za.co.handyflow.platform.privacy.application.Breaches;
import za.co.handyflow.platform.privacy.application.Retention;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.RateLimiter;

import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Which staff may open, approve and read support sessions, breaches and the retention schedule. */
@WebMvcTest({SupportSessionController.class, SupportViewController.class, PrivacyAdminController.class})
@Import(WebMvcTestSecuritySupport.class)
class SupportSessionControllerTest {

    static final UUID ME = UUID.fromString("33333333-3333-4333-8333-333333333333"), ID = UUID.randomUUID();
    static final String S = "/api/v1/admin/support-sessions", P = "/api/v1/admin/privacy";
    static final String OPEN = "{\"tenantSlug\":\"fastprint\",\"ticket\":\"HF-1\",\"reason\":\"The list stays empty\",\"modules\":[\"crm\"],\"minutes\":30}";

    @Autowired MockMvc mvc;
    @Autowired AdminTokenService tokens;
    @Autowired RateLimiter limiter;
    @MockitoBean SupportSessions sessions;
    @MockitoBean Breaches breaches;
    @MockitoBean Retention retention;

    @BeforeEach void staff() {
        when(limiter.tryConsume(anyString(), anyInt(), anyLong())).thenReturn(true);
        when(tokens.read(anyString())).thenReturn(Optional.empty());
        for (String role : new String[]{"SUPERADMIN", "SUPPORT", "FINANCE", "COMMERCIAL", "SECURITY", "READ_ONLY"})
            when(tokens.read(role)).thenReturn(Optional.of(new Session(ME, State.AUTHENTICATED, role, "a@handyflow.co.za", "A")));
    }

    private static MockHttpServletRequestBuilder as(String role, MockHttpServletRequestBuilder r) { return r.header("Authorization", "Bearer " + role).contentType(MediaType.APPLICATION_JSON).content("{}"); }

    @Test @DisplayName("Support opens a session as itself; finance, commercial, security and read-only do not")
    void whoOpens() throws Exception {
        mvc.perform(post(S).contentType(MediaType.APPLICATION_JSON).content(OPEN)).andExpect(status().isUnauthorized());
        for (String r : new String[]{"FINANCE", "COMMERCIAL", "SECURITY", "READ_ONLY"}) mvc.perform(as(r, post(S)).content(OPEN)).andExpect(status().isForbidden());
        verifyNoInteractions(sessions);
        mvc.perform(as("SUPPORT", post(S)).content(OPEN)).andExpect(status().isOk());
        verify(sessions).open(argThat(w -> w.id().equals(ME)), any(), any());
    }

    @Test @DisplayName("Support asks for emergency access and cannot agree to it")
    void emergency() throws Exception {
        mvc.perform(as("SUPPORT", post(S + "/emergencies"))).andExpect(status().isOk());
        for (String step : new String[]{"approve", "refuse", "review"}) for (String r : new String[]{"SUPPORT", "FINANCE", "COMMERCIAL", "READ_ONLY"}) mvc.perform(as(r, post(S + "/" + ID + "/" + step))).andExpect(status().isForbidden());
        when(sessions.approve(any(), eq(ID))).thenThrow(new HandyFlowException("Someone else", HttpStatus.FORBIDDEN, "SECOND_PERSON"));
        mvc.perform(as("SUPERADMIN", post(S + "/" + ID + "/approve"))).andExpect(status().isForbidden()).andExpect(jsonPath("$.errorCode").value("SECOND_PERSON"));
    }

    @Test @DisplayName("A missing ticket is answered with 422")
    void ticket() throws Exception {
        when(sessions.open(any(), any(), any())).thenThrow(new HandyFlowException("Give the number of the ticket", HttpStatus.UNPROCESSABLE_ENTITY, "TICKET_REQUIRED"));
        mvc.perform(as("SUPPORT", post(S))).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.errorCode").value("TICKET_REQUIRED"));
    }

    @Test @DisplayName("The one-time code needs no sign-in, is never stored by a browser and works once")
    void code() throws Exception {
        mvc.perform(post("/api/v1/auth/support-view").contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"abc\"}")).andExpect(status().isOk()).andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")));
        when(sessions.exchange("abc")).thenThrow(new HandyFlowException("used", HttpStatus.UNAUTHORIZED, "CODE_USED"));
        mvc.perform(post("/api/v1/auth/support-view").contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"abc\"}")).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.errorCode").value("CODE_USED"));
    }

    @Test @DisplayName("Breaches are for security and the owner; retention is for the owner; auditors read both")
    void breachesAndRetention() throws Exception {
        for (String r : new String[]{"SUPPORT", "FINANCE", "COMMERCIAL"}) {
            mvc.perform(as(r, get(P + "/breaches"))).andExpect(status().isForbidden());
            mvc.perform(as(r, get(P + "/retention/rules"))).andExpect(status().isForbidden());
        }
        mvc.perform(as("READ_ONLY", get(P + "/breaches"))).andExpect(status().isOk());
        mvc.perform(as("READ_ONLY", post(P + "/breaches"))).andExpect(status().isForbidden());
        mvc.perform(as("SECURITY", post(P + "/breaches"))).andExpect(status().isOk());
        mvc.perform(as("SECURITY", post(P + "/retention/runs"))).andExpect(status().isForbidden());
        mvc.perform(as("SECURITY", put(P + "/retention/rules/AI_LOG"))).andExpect(status().isForbidden());
        mvc.perform(as("SUPERADMIN", post(P + "/retention/dry-runs"))).andExpect(status().isOk());
        verify(retention).dryRun(ME, "a@handyflow.co.za");
    }
}
