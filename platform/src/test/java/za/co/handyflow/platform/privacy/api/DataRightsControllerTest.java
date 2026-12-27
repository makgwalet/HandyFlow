package za.co.handyflow.platform.privacy.api;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import za.co.handyflow.platform.WebMvcTestSecuritySupport;
import za.co.handyflow.platform.privacy.application.AiControls;
import za.co.handyflow.platform.privacy.application.Breaches;
import za.co.handyflow.platform.privacy.application.Closures;
import za.co.handyflow.platform.privacy.application.CompanyExports;
import za.co.handyflow.platform.privacy.application.SupportChoices;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({DataRightsController.class, ExportDownloadController.class})
@Import(WebMvcTestSecuritySupport.class)
class DataRightsControllerTest {

    static final UUID TENANT = UUID.randomUUID(), ME = UUID.randomUUID(), ID = UUID.randomUUID();
    static final String P = "/api/v1/privacy";

    @Autowired MockMvc mvc;
    @MockitoBean SupportChoices support;
    @MockitoBean CompanyExports exports;
    @MockitoBean Closures closures;
    @MockitoBean AiControls ai;
    @MockitoBean Breaches breaches;

    @BeforeEach void who() {
        TenantContext.setTenantId(TENANT.toString());
        TenantContext.setUserId(ME.toString());
        when(closures.current(any(), any())).thenReturn(Optional.empty());
    }

    @AfterEach void clear() { TenantContext.clear(); }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder b) { return b.contentType(MediaType.APPLICATION_JSON).content("{}"); }

    @Test @DisplayName("Nobody without a sign-in")
    void signIn() throws Exception {
        mvc.perform(get(P + "/support-access")).andExpect(status().isUnauthorized());
        mvc.perform(json(post(P + "/exports"))).andExpect(status().isUnauthorized());
    }

    @Test @WithMockUser(authorities = "AUDIT_READ") @DisplayName("Who may read the access log reads the logs here and changes nothing")
    void auditor() throws Exception {
        for (String p : new String[]{"/support-access", "/support-visibility", "/ai", "/ai/calls", "/notices"}) mvc.perform(get(P + p)).andExpect(status().isOk());
        for (MockHttpServletRequestBuilder b : new MockHttpServletRequestBuilder[]{get(P + "/exports"), post(P + "/exports"), post(P + "/exports/" + ID + "/link"), get(P + "/closure"), post(P + "/closure"), post(P + "/closure/confirm"), delete(P + "/closure"),
                put(P + "/ai/CLINIC_LAB"), put(P + "/support-visibility/HEALTH"), delete(P + "/support-visibility/HEALTH"), post(P + "/support-access/" + ID + "/end")}) mvc.perform(json(b)).andExpect(status().isForbidden());
        verifyNoInteractions(exports, closures);
    }

    @Test @WithMockUser(authorities = "USER_READ") @DisplayName("Other people see none of it")
    void others() throws Exception { mvc.perform(get(P + "/support-access")).andExpect(status().isForbidden()); }

    @Test @WithMockUser(authorities = "PRIVACY_MANAGE") @DisplayName("The company and the person come from the sign-in")
    void owner() throws Exception {
        mvc.perform(json(post(P + "/exports")).content("{\"tenantId\":\"" + ID + "\"}")).andExpect(status().isOk());
        verify(exports).ask(eq(TENANT), argThat(m -> m.id().equals(ME)));
        mvc.perform(json(post(P + "/closure")).content("{\"companyName\":\"Nkosi\",\"reason\":\"Sold\"}")).andExpect(status().isOk());
        verify(closures).ask(eq(TENANT), argThat(m -> m.id().equals(ME)), eq("Nkosi"), eq("Sold"));
        mvc.perform(delete(P + "/closure")).andExpect(status().isOk());
        verify(closures).cancel(eq(TENANT), any());
        mvc.perform(json(put(P + "/ai/CLINIC_LAB")).content("{\"on\":true}")).andExpect(status().isOk());
        verify(ai).turn(argThat(t -> t.getValue().equals(TENANT)), eq("CLINIC_LAB"), eq(true), eq(ME), any());
    }

    @Test @WithMockUser(authorities = "PRIVACY_MANAGE") @DisplayName("An export of another company is not found")
    void otherCompany() throws Exception {
        when(exports.one(TENANT, ID)).thenThrow(new HandyFlowException("Export not found", HttpStatus.NOT_FOUND, "NOT_FOUND"));
        mvc.perform(get(P + "/exports/" + ID)).andExpect(status().isNotFound());
    }

    @Test @DisplayName("The download needs a link that is still good, and no sign-in")
    void download() throws Exception {
        when(exports.open("old")).thenThrow(new HandyFlowException("too old", HttpStatus.NOT_FOUND, "LINK_EXPIRED"));
        mvc.perform(get("/api/v1/public/company-exports/old")).andExpect(status().isNotFound()).andExpect(jsonPath("$.errorCode").value("LINK_EXPIRED"));
    }
}
