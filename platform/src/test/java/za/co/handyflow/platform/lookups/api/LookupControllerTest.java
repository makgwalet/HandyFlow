package za.co.handyflow.platform.lookups.api;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import za.co.handyflow.platform.WebMvcTestSecuritySupport;
import za.co.handyflow.platform.lookups.application.Lookups;
import za.co.handyflow.platform.shared.ListPage;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(LookupController.class)
@Import(WebMvcTestSecuritySupport.class)
class LookupControllerTest {

    static final UUID TENANT = UUID.randomUUID();
    static final String ME = "7b0c1f6e-3f0f-4b7e-9d53-0f3a6f0a1b11", BASE = "/api/v1/lookups/customers";

    @Autowired MockMvc mvc;
    @MockitoBean Lookups lookups;

    @BeforeEach void who() { TenantContext.setTenantId(TENANT.toString()); TenantContext.setUserId(ME); }
    @AfterEach void clear() { TenantContext.clear(); }

    @Test @DisplayName("Nobody without a sign-in") void anonymous() throws Exception { mvc.perform(get(BASE)).andExpect(status().is4xxClientError()); }

    @Test @WithMockUser(username = ME, authorities = "CUSTOMER_READ") @DisplayName("The company and the person come from the token; the answer has id, label, hint and status")
    void find() throws Exception {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        when(lookups.find(any(), any(), any(), any(), any(), any(), any())).thenReturn(new ListPage<>(List.of(new Lookups.Item(a, "Nkosi", "012", "ACTIVE")), null, null));
        mvc.perform(get(BASE).param("q", "nk").param("size", "5").param("ids", a + "," + b).param("tenantId", UUID.randomUUID().toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.items[0].id").value(a.toString())).andExpect(jsonPath("$.data.items[0].label").value("Nkosi"))
                .andExpect(jsonPath("$.data.items[0].hint").value("012")).andExpect(jsonPath("$.data.items[0].status").value("ACTIVE"));
        verify(lookups).find("customers", TenantId.of(TENANT), Set.of("CUSTOMER_READ"), UUID.fromString(ME), "nk", 5, List.of(a, b));
    }

    @Test @WithMockUser(username = ME, authorities = "INVOICE_READ") @DisplayName("Without the right to read the record: 403")
    void refused() throws Exception {
        when(lookups.find(any(), any(), any(), any(), any(), any(), any())).thenThrow(new AccessDeniedException("no"));
        mvc.perform(get(BASE)).andExpect(status().isForbidden());
    }
}
