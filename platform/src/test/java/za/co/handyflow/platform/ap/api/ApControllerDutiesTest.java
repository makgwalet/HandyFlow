package za.co.handyflow.platform.ap.api;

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
import za.co.handyflow.platform.ap.dto.NextStepResponse;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Which right each step of paying a supplier asks for, and that the company comes from the token. */
@WebMvcTest(ApController.class)
@Import(WebMvcTestSecuritySupport.class)
class ApControllerDutiesTest {

    static final UUID ID = UUID.fromString("44444444-4444-4444-8444-444444444444");
    static final String AP = "/api/v1/ap", REJECT = AP + "/bills/" + ID + "/reject", REASON = "{\"reason\":\"Wrong price\"}";
    static final TenantId TENANT = TenantId.of(UUID.fromString(WebMvcTestSecuritySupport.TEST_TENANT_ID));

    @Autowired MockMvc mvc;
    @MockitoBean ApService ap;
    @MockitoBean ApRecurringBillService recurring;
    @MockitoBean ApSupplierBankingService banking;
    @MockitoBean ApRemittanceEmailService remittance;
    @MockitoBean ApPdfGenerator pdf;
    @MockitoBean ApCreditNoteService credits;
    @MockitoBean ApCancelledBillsReport report;

    @Test @WithMockUser(authorities = {"AP_READ", "AP_MANAGE"})
    @DisplayName("Whoever captures bills cannot approve, reject, pay, release, confirm or switch the checks on")
    void capturing() throws Exception {
        for (String step : List.of("/bills/" + ID + "/approve", "/bills/" + ID + "/reject", "/bills/" + ID + "/pay", "/batches/" + ID + "/submit", "/batches/" + ID + "/confirm-paid", "/payment-checks/on"))
            mvc.perform(post(AP + step).contentType(MediaType.APPLICATION_JSON).content(REASON)).andExpect(status().isForbidden());
        verifyNoInteractions(ap);
    }

    @Test @WithMockUser(authorities = "AP_APPROVE")
    @DisplayName("AP_APPROVE rejects, with the reason; it alone does not switch the checks on")
    void rejecting() throws Exception {
        when(ap.rejectBill(eq(TENANT), eq(ID), eq("Wrong price"), any())).thenThrow(new HandyFlowException("Bill 1 is already rejected", HttpStatus.CONFLICT, "BILL_REJECTED"));
        mvc.perform(post(REJECT).contentType(MediaType.APPLICATION_JSON).content(REASON)).andExpect(status().isConflict());
        verify(ap).rejectBill(eq(TENANT), eq(ID), eq("Wrong price"), any());
        mvc.perform(post(AP + "/payment-checks/on")).andExpect(status().isForbidden());
    }

    @Test @WithMockUser(authorities = "AP_APPROVE")
    @DisplayName("Another company's bill: 404")
    void otherCompany() throws Exception {
        when(ap.rejectBill(any(), any(), any(), any())).thenThrow(new ResourceNotFoundException("Bill", ID.toString()));
        mvc.perform(post(REJECT).contentType(MediaType.APPLICATION_JSON).content(REASON)).andExpect(status().isNotFound());
    }

    @Test @WithMockUser(authorities = "AP_READ")
    @DisplayName("AP_READ sees who acts next")
    void next() throws Exception {
        when(ap.nextForBill(eq(TENANT), eq(ID), any())).thenReturn(new NextStepResponse("APPROVE", List.of("Ben X"), false, false, null));
        mvc.perform(get(AP + "/bills/" + ID + "/next")).andExpect(status().isOk()).andExpect(jsonPath("$.data.people[0]").value("Ben X"));
        mvc.perform(get(AP + "/bills/" + ID + "/history")).andExpect(status().isOk());
        mvc.perform(get(AP + "/batches/" + ID + "/next")).andExpect(status().isOk());
        mvc.perform(get(AP + "/payment-checks")).andExpect(status().isOk());
    }

    @Test @WithMockUser(authorities = "AP_PAY")
    @DisplayName("AP_PAY takes the bank file")
    void bankFile() throws Exception {
        when(ap.exportBatchCsv(eq(TENANT), eq(ID), any())).thenReturn(new ApService.BankFile("EFT-0001", "a,b\n".getBytes(), "00"));
        mvc.perform(get(AP + "/batches/" + ID + "/export")).andExpect(status().isOk()).andExpect(content().string("a,b\n"));
    }

    @Test @WithMockUser(authorities = {"BILLING_READ", "BILLING_MANAGE"})
    @DisplayName("The Billing rights open nothing in Payables")
    void billingRights() throws Exception {
        for (String page : List.of("/summary", "/aging", "/bills", "/batches", "/supplier-banking", "/credit-notes", "/recurring-templates", "/bills/" + ID, "/batches/" + ID + "/export"))
            mvc.perform(get(AP + page)).andExpect(status().isForbidden());
        for (String step : List.of("/bills/" + ID + "/cancel", "/batches/" + ID + "/cancel")) mvc.perform(post(AP + step)).andExpect(status().isForbidden());
        verifyNoInteractions(ap, banking, credits, recurring);
    }

    @Test @DisplayName("No method of the controller names a Billing right")
    void nowhere() {
        for (var m : ApController.class.getDeclaredMethods()) {
            var rule = m.getAnnotation(org.springframework.security.access.prepost.PreAuthorize.class);
            if (java.lang.reflect.Modifier.isPublic(m.getModifiers())) {
                org.junit.jupiter.api.Assertions.assertNotNull(rule, m.getName());
                org.junit.jupiter.api.Assertions.assertFalse(rule.value().contains("BILLING_"), m.getName());
            }
        }
    }
}
