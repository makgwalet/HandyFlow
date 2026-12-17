package za.co.handyflow.platform.agriculture.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import za.co.handyflow.platform.WebMvcTestSecuritySupport;
import za.co.handyflow.platform.agriculture.application.internal.AgFarmAccessService;
import za.co.handyflow.platform.agriculture.domain.rules.AgFarmAccessRules;
import za.co.handyflow.platform.billing.FeatureGuard;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(AgFarmAccessController.class)
@Import(WebMvcTestSecuritySupport.class)
class AgFarmAccessControllerTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;

    @MockitoBean AgFarmAccessService accessService;
    @MockitoBean FeatureGuard featureGuard;

    static final String BASE = "/api/v1/agriculture/farm-access";
    final UUID user = UUID.randomUUID();
    final UUID farm = UUID.randomUUID();

    @AfterEach
    void clearTenantContext() { TenantRequests.clear(); }

    @Test
    @WithMockUser(authorities = "AGRICULTURE_ADMIN")
    @DisplayName("GET reads the user's list")
    void readsTheList() throws Exception {
        when(accessService.scopeOf(user)).thenReturn(AgFarmAccessRules.restrictedTo(List.of(farm)));

        TenantRequests.asTenant(mvc, get(BASE).param("userId", user.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.restricted").value(true))
                .andExpect(jsonPath("$.data.farmIds[0]").value(farm.toString()));
    }

    @Test
    @WithMockUser(authorities = "AGRICULTURE_ADMIN")
    @DisplayName("PUT sets the list through the service")
    void setsTheList() throws Exception {
        when(accessService.setScope(eq(user), eq(true), any())).thenReturn(AgFarmAccessRules.restrictedTo(List.of(farm)));
        String body = mapper.writeValueAsString(java.util.Map.of("restricted", true, "farmIds", List.of(farm)));

        TenantRequests.asTenant(mvc, put(BASE).param("userId", user.toString()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.farmIds[0]").value(farm.toString()));

        verify(accessService).setScope(eq(user), eq(true), any());
    }

    @Test
    @WithMockUser(authorities = {"AGRICULTURE_READ", "AGRICULTURE_FARM_SETUP_MANAGE"})
    @DisplayName("without AGRICULTURE_ADMIN both are refused, and nothing is set")
    void notForAnyoneButOwners() throws Exception {
        TenantRequests.asTenant(mvc, get(BASE).param("userId", user.toString())).andExpect(status().isForbidden());
        TenantRequests.asTenant(mvc, put(BASE).param("userId", user.toString()).contentType(MediaType.APPLICATION_JSON).content("{\"restricted\":false}"))
                .andExpect(status().isForbidden());
        verify(accessService, never()).setScope(any(), anyBoolean(), any());
    }
}
