package za.co.handyflow.platform.billing.api;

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
import za.co.handyflow.platform.billing.invoicing.BillingOverview;
import za.co.handyflow.platform.billing.invoicing.ChangeService;
import za.co.handyflow.platform.billing.invoicing.ChangeService.Kind;
import za.co.handyflow.platform.billing.invoicing.ChangeService.Money;
import za.co.handyflow.platform.billing.invoicing.SubscriptionInvoices;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Who may look, who may change, and that the company comes from the token whatever the request says. */
@WebMvcTest(BillingChangesController.class)
@Import(WebMvcTestSecuritySupport.class)
class BillingChangesControllerTest {

    static final String BASE = "/api/v1/billing", ADD = "{\"changes\":[{\"kind\":\"ADD_MODULE\",\"moduleKey\":\"fuel\"}],\"tenantId\":\"99999999-9999-4999-8999-999999999999\"}";
    static final UUID TENANT = UUID.fromString(WebMvcTestSecuritySupport.TEST_TENANT_ID), QUOTE = UUID.fromString("44444444-4444-4444-8444-444444444444");

    @Autowired MockMvc mvc;
    @MockitoBean ChangeService changes;
    @MockitoBean BillingOverview overview;
    @MockitoBean SubscriptionInvoices invoices;

    private static ChangeService.Result result() {
        return new ChangeService.Result(QUOTE, null, "NOW", "ZAR", new Money("1500.00", "225.00", "1725.00", null), new Money("1850.00", "277.50", "2127.50", null), new Money("350.00", "52.50", "402.50", null),
                new Money("135.48", "20.32", "155.80", "12 of 31 days"), List.of(), List.of(), List.of(), List.of(), null);
    }

    @Test @DisplayName("Every address needs a sign-in")
    void needsASignIn() throws Exception {
        mvc.perform(get(BASE + "/overview")).andExpect(status().is4xxClientError());
        mvc.perform(get(BASE + "/invoices")).andExpect(status().is4xxClientError());
        mvc.perform(post(BASE + "/changes/preview").contentType(MediaType.APPLICATION_JSON).content(ADD)).andExpect(status().is4xxClientError());
        verifyNoInteractions(changes, overview, invoices);
    }

    @Test @WithMockUser(authorities = "BILLING_READ")
    @DisplayName("Someone who may only look can preview, in money with two decimals, but not change or undo")
    void lookingOnly() throws Exception {
        when(changes.preview(eq(TENANT), any(), any())).thenReturn(result());
        mvc.perform(post(BASE + "/changes/preview").contentType(MediaType.APPLICATION_JSON).content(ADD)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.quoteId").value(QUOTE.toString()))
                .andExpect(jsonPath("$.data.chargeNow.incVat").value("155.80"))
                .andExpect(jsonPath("$.data.chargeNow.reason").value("12 of 31 days"))
                .andExpect(jsonPath("$.data.next.incVat").value("2127.50"));
        verify(changes).preview(eq(TENANT), argThat(c -> c.get(0).kind() == Kind.ADD_MODULE && "fuel".equals(c.get(0).moduleKey())), any());
        mvc.perform(post(BASE + "/changes").contentType(MediaType.APPLICATION_JSON).content("{\"quoteId\":\"" + QUOTE + "\"}")).andExpect(status().isForbidden());
        mvc.perform(delete(BASE + "/changes/" + QUOTE)).andExpect(status().isForbidden());
    }

    @Test @WithMockUser(authorities = "BILLING_MANAGE")
    @DisplayName("A change takes a quote; without one it is refused, and an old one gives 409 with its code")
    void changing() throws Exception {
        when(changes.confirm(eq(TENANT), eq(QUOTE), any())).thenReturn(result()).thenThrow(new HandyFlowException("Old", HttpStatus.CONFLICT, "QUOTE_EXPIRED"));
        String body = "{\"quoteId\":\"" + QUOTE + "\"}";
        mvc.perform(post(BASE + "/changes").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isBadRequest());
        mvc.perform(post(BASE + "/changes").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk());
        mvc.perform(post(BASE + "/changes").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isConflict()).andExpect(jsonPath("$.errorCode").value("QUOTE_EXPIRED"));
    }

    @Test @WithMockUser(authorities = {"BILLING_READ", "BILLING_MANAGE"})
    @DisplayName("Another company's change or invoice is 404")
    void anotherCompany() throws Exception {
        doThrow(new HandyFlowException("Not found", HttpStatus.NOT_FOUND, "NOT_FOUND")).when(changes).undo(eq(TENANT), any(), any());
        when(invoices.pdfForCompany(eq(TENANT), any())).thenThrow(new HandyFlowException("Not found", HttpStatus.NOT_FOUND, "NOT_FOUND"));
        mvc.perform(delete(BASE + "/changes/" + QUOTE)).andExpect(status().isNotFound());
        mvc.perform(get(BASE + "/invoices/" + QUOTE + "/pdf")).andExpect(status().isNotFound());
    }
}
