package za.co.handyflow.platform.ap.api;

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
import za.co.handyflow.platform.ap.application.internal.*;
import za.co.handyflow.platform.ap.dto.BillResponse;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Who may cancel a supplier bill: asking needs AP_MANAGE, agreeing needs AP_APPROVE as well. */
@WebMvcTest(ApController.class)
@Import(WebMvcTestSecuritySupport.class)
class ApControllerCancelTest {

    static final UUID BILL = UUID.fromString("44444444-4444-4444-8444-444444444444");
    static final String ONE = "/api/v1/ap/bills/" + BILL + "/cancel", REPORT = "/api/v1/ap/reports/cancelled-with-journal";
    static final TenantId TENANT = TenantId.of(UUID.fromString(WebMvcTestSecuritySupport.TEST_TENANT_ID));

    @Autowired MockMvc mvc;
    @MockitoBean ApService ap;
    @MockitoBean ApRecurringBillService recurring;
    @MockitoBean ApSupplierBankingService banking;
    @MockitoBean ApRemittanceEmailService remittance;
    @MockitoBean ApPdfGenerator pdf;
    @MockitoBean ApCreditNoteService credits;
    @MockitoBean ApCancelledBillsReport report;

    @BeforeEach void answers() {
        BigDecimal r100 = new BigDecimal("100");
        when(ap.cancelBill(any(), any(), any(), any())).thenReturn(new BillResponse(BILL, null, "Alpha", "1", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31), "OTHER", "Stock", r100, BigDecimal.ZERO, r100, "ZAR",
                "APPROVED", false, 1, false, false, null, null, null, null, null, null, null, null, null, null, null, BigDecimal.ZERO, BigDecimal.ZERO, r100, null, null, "Captured twice", true, null, null, null, null));
    }

    @Test @DisplayName("Not signed in: nothing")
    void signedOut() throws Exception {
        for (String step : List.of("", "/confirm", "/keep")) mvc.perform(post(ONE + step)).andExpect(status().is4xxClientError());
        mvc.perform(get(REPORT)).andExpect(status().is4xxClientError());
        verifyNoInteractions(ap, report);
    }

    @Test @WithMockUser(authorities = "AP_MANAGE")
    @DisplayName("AP_MANAGE asks and keeps, and does not agree")
    void managing() throws Exception {
        mvc.perform(post(ONE).contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Captured twice\"}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("A second person has to agree before the bill is cancelled"));
        verify(ap).cancelBill(eq(TENANT), eq(BILL), eq("Captured twice"), any());
        mvc.perform(post(ONE + "/keep")).andExpect(status().isOk());
        mvc.perform(post(ONE + "/confirm")).andExpect(status().isForbidden());
        verify(ap, never()).confirmCancel(any(), any(), any());
        mvc.perform(get(REPORT)).andExpect(status().isForbidden());
    }

    @Test @WithMockUser(authorities = "AP_APPROVE")
    @DisplayName("AP_APPROVE alone does not agree either")
    void approving() throws Exception {
        mvc.perform(post(ONE + "/confirm")).andExpect(status().isForbidden());
        mvc.perform(post(ONE)).andExpect(status().isForbidden());
    }

    @Test @WithMockUser(authorities = {"AP_MANAGE", "AP_APPROVE", "AP_READ"})
    @DisplayName("Both together agree; a refusal reaches the screen in words")
    void both() throws Exception {
        mvc.perform(post(ONE + "/confirm")).andExpect(status().isOk());
        verify(ap).confirmCancel(eq(TENANT), eq(BILL), any());
        when(ap.confirmCancel(any(), any(), any())).thenThrow(new HandyFlowException("Bill 1 is already cancelled", HttpStatus.CONFLICT, "BILL_CANCELLED"));
        mvc.perform(post(ONE + "/confirm")).andExpect(status().isConflict()).andExpect(jsonPath("$.message").value("Bill 1 is already cancelled"));
        mvc.perform(get(REPORT)).andExpect(status().isOk());
        verify(report).list(TENANT);
    }
}
