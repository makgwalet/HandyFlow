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
import za.co.handyflow.platform.billing.invoicing.BillingRecords;
import za.co.handyflow.platform.billing.invoicing.Marketplace;
import za.co.handyflow.platform.billing.invoicing.SubscriptionCatalogue;
import za.co.handyflow.platform.billing.invoicing.SubscriptionInvoices;
import za.co.handyflow.platform.identity.TenantBillingDetails;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Only the price list is public. The rest needs BILLING_READ, changes need BILLING_MANAGE, and the company comes from the token. */
@WebMvcTest(BillingCentreController.class)
@Import(WebMvcTestSecuritySupport.class)
class BillingCentreControllerTest {

    static final String BASE = "/api/v1/billing";
    static final UUID TENANT = UUID.fromString(WebMvcTestSecuritySupport.TEST_TENANT_ID), SOME = UUID.fromString("44444444-4444-4444-8444-444444444444");

    @Autowired MockMvc mvc;
    @MockitoBean SubscriptionCatalogue catalogue;
    @MockitoBean Marketplace marketplace;
    @MockitoBean za.co.handyflow.platform.billing.invoicing.ModuleUsage usage;
    @MockitoBean BillingRecords records;
    @MockitoBean SubscriptionInvoices invoices;
    @MockitoBean TenantBillingDetails details;

    @Test @DisplayName("Only the catalogue is readable without signing in")
    void onlyTheCatalogueIsPublic() throws Exception {
        when(catalogue.view()).thenReturn(new SubscriptionCatalogue.View("ZAR", "15", 30, List.of(), List.of()));
        mvc.perform(get(BASE + "/catalogue")).andExpect(status().isOk()).andExpect(jsonPath("$.data.vatPercent").value("15"));
        for (String path : List.of("/marketplace", "/module-usage", "/history", "/documents", "/details", "/credit-notes/" + SOME + "/pdf"))
            mvc.perform(get(BASE + path)).andExpect(status().is4xxClientError());
        verifyNoInteractions(marketplace, usage, records, invoices, details);
    }

    @Test @WithMockUser(authorities = "USER_READ")
    @DisplayName("A colleague without a billing right sees nothing here")
    void withoutARight() throws Exception {
        for (String path : List.of("/marketplace", "/module-usage", "/history", "/documents", "/details")) mvc.perform(get(BASE + path)).andExpect(status().isForbidden());
    }

    @Test @WithMockUser(authorities = "BILLING_READ")
    @DisplayName("Looking is for the company in the token, whatever the address says; changing is refused")
    void lookingOnly() throws Exception {
        when(records.history(any(), anyInt(), anyInt())).thenReturn(new BillingRecords.Page<>(List.of(), 0));
        mvc.perform(get(BASE + "/history?tenantId=" + SOME)).andExpect(status().isOk());
        verify(records).history(TENANT, 0, 25);
        mvc.perform(get(BASE + "/module-usage?tenantId=" + SOME)).andExpect(status().isOk());
        verify(usage).of(TENANT);
        mvc.perform(put(BASE + "/details").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isForbidden());
        mvc.perform(post(BASE + "/changes/" + SOME + "/reason").contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"x\"}")).andExpect(status().isForbidden());
        when(invoices.creditNotePdfForCompany(TENANT, SOME)).thenThrow(new HandyFlowException("Not found", HttpStatus.NOT_FOUND, "NOT_FOUND"));
        mvc.perform(get(BASE + "/credit-notes/" + SOME + "/pdf")).andExpect(status().isNotFound());
    }

    @Test @WithMockUser(authorities = "BILLING_MANAGE")
    @DisplayName("Details are checked before they are saved, and an empty reason is not sent on")
    void changing() throws Exception {
        mvc.perform(put(BASE + "/details").contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"not an address\"}")).andExpect(status().isBadRequest());
        mvc.perform(put(BASE + "/details").contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"a@b.co.za\",\"purchaseOrderNumber\":\"PO-7\"}")).andExpect(status().isOk());
        verify(details).update(TENANT, null, "a@b.co.za", null, "PO-7");
        mvc.perform(post(BASE + "/changes/" + SOME + "/reason").contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\" \"}")).andExpect(status().isBadRequest());
        verify(records, never()).removalReason(any(), any(), any(), any());
        mvc.perform(post(BASE + "/changes/" + SOME + "/reason").contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Too dear\"}")).andExpect(status().isOk());
        verify(records).removalReason(eq(TENANT), eq(SOME), eq("Too dear"), any());
    }
}
