package za.co.handyflow.platform.legalpractice.api;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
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
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.legalpractice.application.internal.LpBillingService;
import za.co.handyflow.platform.legalpractice.application.internal.LpPostingService;
import za.co.handyflow.platform.legalpractice.dto.PostingDtos.Posting;
import za.co.handyflow.platform.legalpractice.dto.RecordInvoicePaymentRequest;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Who may see and change how a firm's ledger follows its invoices, and what a recorded payment passes on. */
@WebMvcTest({LpPostingController.class, LpInvoiceController.class})
@Import(WebMvcTestSecuritySupport.class)
class LpPostingControllerTest {

    @Autowired MockMvc mvc;
    @MockitoBean LpPostingService posting;
    @MockitoBean LpBillingService billing;
    @MockitoBean FeatureGuard featureGuard;

    static final String BASE = "/api/v1/legal-practice/posting";
    final UUID tenant = UUID.randomUUID(), user = UUID.randomUUID();

    @BeforeEach void signIn() {
        TenantContext.setTenantId(tenant.toString());
        TenantContext.setUserId(user.toString());
        TenantContext.setUserName("Admin Person");
        when(posting.get(any())).thenReturn(new Posting("ISSUE", true, null, List.of(), 0, 2));
    }

    @AfterEach void signOut() { TenantContext.clear(); }

    @Test @WithMockUser(authorities = "LEGALPRACTICE_MANAGE") @DisplayName("Someone who records payments sees the rule and the bank accounts, and cannot change the rule")
    void manage() throws Exception {
        mvc.perform(get(BASE)).andExpect(status().isOk()).andExpect(jsonPath("$.data.rule").value("ISSUE")).andExpect(jsonPath("$.data.toCorrect").value(2));
        mvc.perform(put(BASE).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"rule\":\"NONE\"}")).andExpect(status().isForbidden());
        mvc.perform(post(BASE + "/catch-up").with(csrf())).andExpect(status().isForbidden());
        verify(posting, never()).change(any(), any(), any(), any(), any());
    }

    @Test @WithMockUser(authorities = "LEGALPRACTICE_READ") @DisplayName("A reader does not see the bank accounts")
    void reader() throws Exception { mvc.perform(get(BASE)).andExpect(status().isForbidden()); }

    @Test @WithMockUser(authorities = "LEGALPRACTICE_ADMIN") @DisplayName("An administrator changes it, for the company of the token; a rule is required")
    void admin() throws Exception {
        mvc.perform(put(BASE).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"rule\":\"NONE\"}")).andExpect(status().isOk());
        verify(posting).change(TenantId.of(tenant), "NONE", null, user, "Admin Person");
        mvc.perform(put(BASE).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isBadRequest());
        mvc.perform(post(BASE + "/catch-up").with(csrf())).andExpect(status().isOk());
        verify(posting).catchUp(TenantId.of(tenant));
    }

    @Test @WithMockUser(authorities = "LEGALPRACTICE_MANAGE") @DisplayName("A payment passes on its bank account, day, reference and key, and who recorded it")
    void payment() throws Exception {
        UUID invoice = UUID.randomUUID(), bank = UUID.randomUUID();
        mvc.perform(post("/api/v1/legal-practice/invoices/" + invoice + "/record-payment").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\":400.00,\"bankAccountId\":\"" + bank + "\",\"paymentDate\":\"2026-12-30\",\"method\":\"EFT\",\"reference\":\"R1\",\"idempotencyKey\":\"k\"}")).andExpect(status().isCreated());
        verify(billing).recordPayment(eq(TenantId.of(tenant)), eq(invoice),
                eq(new RecordInvoicePaymentRequest(new BigDecimal("400.00"), bank, LocalDate.of(2026, 12, 30), "EFT", "R1", "k")), eq(user), eq("Admin Person"));
    }
}
