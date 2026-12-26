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
import za.co.handyflow.platform.identity.access.AccessExplanation;
import za.co.handyflow.platform.identity.access.Memberships;
import za.co.handyflow.platform.identity.access.RoleAssignments;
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

@WebMvcTest(PeopleAccessController.class)
@Import(WebMvcTestSecuritySupport.class)
class PeopleAccessControllerTest {

    static final UUID TENANT = UUID.randomUUID(), PERSON = UUID.randomUUID();
    static final String ME = "7b0c1f6e-3f0f-4b7e-9d53-0f3a6f0a1b11", BASE = "/api/v1/people/{id}";

    @Autowired MockMvc mvc;
    @MockitoBean RoleAssignments assignments;
    @MockitoBean AccessExplanation explanation;
    @MockitoBean Memberships memberships;

    @BeforeEach void who() { TenantContext.setTenantId(TENANT.toString()); TenantContext.setUserId(ME); }
    @AfterEach void clear() { TenantContext.clear(); }

    private org.springframework.test.web.servlet.ResultActions send(String path, String body, Object... ids) throws Exception { return mvc.perform(post(BASE + path, ids).contentType(MediaType.APPLICATION_JSON).content(body)); }

    @Test @DisplayName("Without a sign-in there is nothing here")
    void anonymous() throws Exception {
        mvc.perform(get(BASE + "/access/explain", PERSON)).andExpect(status().is4xxClientError());
        send("/end", "{\"reason\":\"x\"}", PERSON).andExpect(status().is4xxClientError());
        verify(explanation, never()).explain(any(), any(), any());
    }

    @Test @WithMockUser(username = ME, authorities = "USER_READ") @DisplayName("Anybody sees their own access, and nobody else's without ROLE_READ")
    void ownAccess() throws Exception {
        when(assignments.of(any(), any())).thenReturn(List.of());
        mvc.perform(get(BASE + "/access", UUID.fromString(ME))).andExpect(status().isOk());
        mvc.perform(get(BASE + "/access/explain", UUID.fromString(ME)).param("permission", "FUEL_READ")).andExpect(status().isOk());
        verify(explanation).explain(TenantId.of(TENANT), UUID.fromString(ME), "FUEL_READ");
        mvc.perform(get(BASE + "/access", PERSON)).andExpect(status().isForbidden());
        mvc.perform(get(BASE + "/access/explain", PERSON)).andExpect(status().isForbidden());
    }

    @Test @WithMockUser(username = ME, authorities = "ROLE_READ") @DisplayName("Reading is not changing")
    void rights() throws Exception {
        String give = "{\"roleId\":\"" + UUID.randomUUID() + "\",\"reason\":\"x\"}";
        send("/assignments", give, PERSON).andExpect(status().isForbidden());
        mvc.perform(put(BASE + "/assignments/{a}", PERSON, UUID.randomUUID()).contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"x\"}")).andExpect(status().isForbidden());
        send("/assignments/{a}/take-away", "{\"reason\":\"x\"}", PERSON, UUID.randomUUID()).andExpect(status().isForbidden());
        send("/end", "{\"reason\":\"x\"}", PERSON).andExpect(status().isForbidden());
    }

    @Test @WithMockUser(username = ME, authorities = {"USER_UPDATE", "ROLE_READ"}) @DisplayName("Giving needs a role and a reason; a person or role of another company is 404")
    void giving() throws Exception {
        UUID role = UUID.randomUUID();
        send("/assignments", "{\"roleId\":\"" + role + "\"}", PERSON).andExpect(status().is4xxClientError());
        send("/assignments", "{\"reason\":\"x\"}", PERSON).andExpect(status().is4xxClientError());
        verify(assignments, never()).give(any(), any(), any(), any());
        send("/assignments", "{\"roleId\":\"" + role + "\",\"reason\":\"cover\",\"until\":\"2027-01-31T00:00:00Z\",\"approvalLimit\":5000,\"tenantId\":\"" + UUID.randomUUID() + "\"}", PERSON).andExpect(status().isCreated());
        verify(assignments).give(eq(TenantId.of(TENANT)), eq(UUID.fromString(ME)), eq(PERSON), any());
        when(explanation.explain(any(), any(), any())).thenThrow(new HandyFlowException("Person not found", HttpStatus.NOT_FOUND, "NOT_FOUND"));
        mvc.perform(get(BASE + "/access/explain", UUID.randomUUID())).andExpect(status().isNotFound()).andExpect(jsonPath("$.errorCode").value("NOT_FOUND"));
    }
}
