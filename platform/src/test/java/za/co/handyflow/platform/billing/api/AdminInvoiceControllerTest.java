package za.co.handyflow.platform.billing.api;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import za.co.handyflow.platform.WebMvcTestSecuritySupport;
import za.co.handyflow.platform.admin.application.internal.AdminTokenService;
import za.co.handyflow.platform.admin.application.internal.AdminTokenService.Session;
import za.co.handyflow.platform.admin.application.internal.AdminTokenService.State;
import za.co.handyflow.platform.billing.invoicing.InvoiceEngine.Actor;
import za.co.handyflow.platform.billing.invoicing.SubscriptionInvoices;
import za.co.handyflow.platform.shared.RateLimiter;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The invoice addresses the staff portal uses are the same as before; who may use them is decided by the staff role. */
@WebMvcTest(AdminInvoiceController.class)
@Import(WebMvcTestSecuritySupport.class)
class AdminInvoiceControllerTest {

    static final UUID ADMIN = UUID.fromString("33333333-3333-4333-8333-333333333333"), INVOICE = UUID.fromString("55555555-5555-4555-8555-555555555555");
    static final Actor ME = new Actor(ADMIN, "a@handyflow.co.za");
    static final String ONE = "/api/v1/admin/invoices/" + INVOICE;

    @Autowired MockMvc mvc;
    @Autowired AdminTokenService tokens;
    @Autowired RateLimiter rateLimiter;
    @MockitoBean SubscriptionInvoices invoices;
    @MockitoBean za.co.handyflow.platform.billing.invoicing.UsageCounting counting;

    @BeforeEach void sessions() {
        when(rateLimiter.tryConsume(anyString(), anyInt(), anyLong())).thenReturn(true);
        when(tokens.read(anyString())).thenReturn(Optional.empty());
        for (String role : new String[]{"FINANCE", "READ_ONLY"}) when(tokens.read(role)).thenReturn(Optional.of(new Session(ADMIN, State.AUTHENTICATED, role, ME.email(), "A")));
    }

    private static MockHttpServletRequestBuilder as(String token, MockHttpServletRequestBuilder r) {
        return r.header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON);
    }

    @Test @DisplayName("Without a staff token nothing opens; READ_ONLY can look and not act")
    void whoMayDoWhat() throws Exception {
        mvc.perform(get("/api/v1/admin/invoices")).andExpect(status().is4xxClientError());
        mvc.perform(as("a-company-token", get("/api/v1/admin/invoices"))).andExpect(status().is4xxClientError());
        for (String act : new String[]{"/send", "/mark-paid", "/void", "/payments", "/credit-notes"})
            mvc.perform(as("READ_ONLY", post(ONE + act)).content("{}")).andExpect(status().isForbidden());
        verifyNoInteractions(invoices);
    }

    @Test @DisplayName("The person signed in is the one recorded; the payment key is passed on")
    void actions() throws Exception {
        mvc.perform(as("FINANCE", post(ONE + "/send"))).andExpect(status().isOk());
        verify(invoices).send(INVOICE, ME);
        mvc.perform(as("FINANCE", post(ONE + "/payments")).header("Idempotency-Key", "k1").content("{\"amount\":100.50,\"method\":\"EFT\"}")).andExpect(status().isOk());
        verify(invoices).pay(INVOICE, new BigDecimal("100.50"), "EFT", null, null, "k1", ME);
        mvc.perform(as("FINANCE", post(ONE + "/payments")).content("{\"method\":\"CASH\"}")).andExpect(status().isBadRequest());
        mvc.perform(as("FINANCE", post("/api/v1/admin/credit-notes/" + INVOICE + "/approve"))).andExpect(status().isOk());
        verify(invoices).decideCredit(INVOICE, true, ME);
        mvc.perform(as("FINANCE", put("/api/v1/admin/tenants/zeta/active-workers")).content("{\"month\":\"2027-13\",\"count\":4}")).andExpect(status().isBadRequest());
    }

    @Test @DisplayName("Usage: READ_ONLY sees the numbers, FINANCE may enter one that is missing")
    void usage() throws Exception {
        String one = "/api/v1/admin/tenants/zeta/usage", body = "{\"moduleKey\":\"accountant\",\"month\":\"2027-02\",\"count\":4}";
        mvc.perform(get("/api/v1/admin/billing/usage?month=2027-02")).andExpect(status().is4xxClientError());
        mvc.perform(as("READ_ONLY", get("/api/v1/admin/billing/usage?month=2027-02"))).andExpect(status().isOk());
        verify(counting).list(java.time.YearMonth.of(2027, 2));
        mvc.perform(as("READ_ONLY", put(one)).content(body)).andExpect(status().isForbidden());
        mvc.perform(as("FINANCE", put(one)).content(body.replace("4}", "-1}"))).andExpect(status().isBadRequest());
        mvc.perform(as("FINANCE", put(one)).content(body.replace(",\"count\":4", ""))).andExpect(status().isBadRequest());
        verify(counting, org.mockito.Mockito.never()).enter(anyString(), anyString(), any(), anyInt(), any());
        mvc.perform(as("FINANCE", put(one)).content(body)).andExpect(status().isOk());
        verify(counting).enter("zeta", "accountant", java.time.YearMonth.of(2027, 2), 4, ME);
    }
}
