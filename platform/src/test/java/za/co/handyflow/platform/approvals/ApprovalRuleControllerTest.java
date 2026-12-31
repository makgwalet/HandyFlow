package za.co.handyflow.platform.approvals;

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
import za.co.handyflow.platform.approvals.api.ApprovalRuleController;
import za.co.handyflow.platform.approvals.application.internal.ApprovalEngineService;
import za.co.handyflow.platform.approvals.application.internal.AutomaticApprovals;
import za.co.handyflow.platform.approvals.dto.AutomaticApproval;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Who sees the documents without a rule, and how a clash reaches the screen. */
@WebMvcTest(ApprovalRuleController.class)
@Import(WebMvcTestSecuritySupport.class)
class ApprovalRuleControllerTest {

    @Autowired MockMvc mvc;
    @MockitoBean ApprovalEngineService engine;
    @MockitoBean AutomaticApprovals automatic;

    static final String BASE = "/api/v1/approvals/rules";
    final UUID tenant = UUID.randomUUID();

    @BeforeEach void signIn() { TenantContext.setTenantId(tenant.toString()); }
    @AfterEach void signOut() { TenantContext.clear(); }

    @Test @WithMockUser(authorities = "APPROVALS_MANAGE") @DisplayName("The list is the company's own")
    void list() throws Exception {
        when(automatic.of(TenantId.of(tenant))).thenReturn(List.of(new AutomaticApproval("fuel", "PRICE", "Fuel prices", true)));
        mvc.perform(get(BASE + "/automatic")).andExpect(status().isOk()).andExpect(jsonPath("$.data[0].label").value("Fuel prices"));
    }

    @Test @WithMockUser(authorities = "AP_APPROVE") @DisplayName("An approver without the right to manage rules does not see it")
    void notForEverybody() throws Exception { mvc.perform(get(BASE + "/automatic")).andExpect(status().isForbidden()); }

    @Test @WithMockUser(authorities = "APPROVALS_MANAGE") @DisplayName("A clash is 409 with the message for the screen")
    void clash() throws Exception {
        when(engine.createRule(any(), any())).thenThrow(new HandyFlowException("Someone else just acted on this", HttpStatus.CONFLICT, "APPROVAL_CLASH"));
        mvc.perform(post(BASE).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"module\":\"ap\",\"entityType\":\"BILL\",\"name\":\"R\",\"priority\":1,\"approvalMode\":\"SEQUENTIAL\",\"approverChain\":\"[]\",\"active\":true}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.message").value("Someone else just acted on this"));
    }
}
