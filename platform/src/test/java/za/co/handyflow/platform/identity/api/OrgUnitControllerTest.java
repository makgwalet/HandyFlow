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
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import za.co.handyflow.platform.WebMvcTestSecuritySupport;
import za.co.handyflow.platform.identity.org.OrgUnits;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(OrgUnitController.class)
@Import(WebMvcTestSecuritySupport.class)
class OrgUnitControllerTest {

    static final UUID TENANT = UUID.randomUUID();
    static final String ME = "7b0c1f6e-3f0f-4b7e-9d53-0f3a6f0a1b11", BASE = "/api/v1/org-units";

    @Autowired MockMvc mvc;
    @MockitoBean OrgUnits units;

    @BeforeEach void who() { TenantContext.setTenantId(TENANT.toString()); TenantContext.setUserId(ME); }
    @AfterEach void clear() { TenantContext.clear(); }

    @Test @DisplayName("Without a sign-in, or without a right about people or settings, there is nothing here")
    void anonymous() throws Exception { mvc.perform(get(BASE)).andExpect(status().is4xxClientError()); }

    @Test @WithMockUser(username = ME, authorities = "INVOICE_READ") @DisplayName("Another right does not open it")
    void otherRight() throws Exception { mvc.perform(get(BASE)).andExpect(status().isForbidden()); }

    @Test @WithMockUser(username = ME, authorities = "USER_UPDATE") @DisplayName("Whoever gives roles sees the places, and does not change them")
    void looking() throws Exception {
        when(units.list(any())).thenReturn(List.of());
        mvc.perform(get(BASE)).andExpect(status().isOk());
        mvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"x\",\"type\":\"TEAM\"}")).andExpect(status().isForbidden());
        mvc.perform(put(BASE + "/{id}", UUID.randomUUID()).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"x\"}")).andExpect(status().isForbidden());
        verify(units, never()).create(any(), any());
    }

    @Test @WithMockUser(username = ME, authorities = "SETTINGS_MANAGE") @DisplayName("The company comes from the token; a unit of another one is 404")
    void changing() throws Exception {
        mvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Durban\",\"type\":\"BRANCH\",\"tenantId\":\"" + UUID.randomUUID() + "\"}")).andExpect(status().isCreated());
        verify(units).create(eq(TenantId.of(TENANT)), any());
        when(units.update(any(), any(), any())).thenThrow(new HandyFlowException("Branch or site not found", HttpStatus.NOT_FOUND, "NOT_FOUND"));
        mvc.perform(put(BASE + "/{id}", UUID.randomUUID()).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"x\"}")).andExpect(status().isNotFound()).andExpect(jsonPath("$.errorCode").value("NOT_FOUND"));
    }
}
