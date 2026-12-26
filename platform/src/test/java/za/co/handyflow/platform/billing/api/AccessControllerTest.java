package za.co.handyflow.platform.billing.api;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import za.co.handyflow.platform.WebMvcTestSecuritySupport;
import za.co.handyflow.platform.billing.EntitlementSamples;
import za.co.handyflow.platform.billing.EntitlementSwitches;
import za.co.handyflow.platform.billing.application.internal.MyAccessService;
import za.co.handyflow.platform.shared.EntitlementSource;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AccessController.class)
@Import({WebMvcTestSecuritySupport.class, MyAccessService.class, AccessControllerTest.Switches.class})
class AccessControllerTest {

    @TestConfiguration
    static class Switches {
        @Bean EntitlementSwitches switches() { return EntitlementSamples.ALL_OFF; }
    }

    @Autowired MockMvc mvc;
    @MockitoBean EntitlementSource entitlements;

    @AfterEach void clear() { TenantContext.clear(); }

    @Test @DisplayName("Needs a sign-in")
    void needsASignIn() throws Exception {
        mvc.perform(get("/api/v1/me/access")).andExpect(status().is4xxClientError());
    }

    @Test @WithMockUser(authorities = "HR_READ")
    @DisplayName("Says what would be refused today: Fuel refuses in its own code, HR is only reported")
    void whatIsOpen() throws Exception {
        when(entitlements.of(TenantId.of(EntitlementSamples.TENANT))).thenReturn(EntitlementSamples.company(EntitlementSamples.active(), EntitlementSamples.row("fleet", "ACTIVE", 299)));
        TenantContext.setTenantId(EntitlementSamples.TENANT.toString());
        mvc.perform(get("/api/v1/me/access")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.state").value("ACTIVE"))
                .andExpect(jsonPath("$.data.stagesOn").value(false))
                .andExpect(jsonPath("$.data.permissions[0]").value("HR_READ"))
                .andExpect(jsonPath("$.data.modules[?(@.key == 'fleet')].open").value(true))
                .andExpect(jsonPath("$.data.modules[?(@.key == 'fuel')].open").value(false))
                .andExpect(jsonPath("$.data.modules[?(@.key == 'hr')].open").value(true));
    }
}
