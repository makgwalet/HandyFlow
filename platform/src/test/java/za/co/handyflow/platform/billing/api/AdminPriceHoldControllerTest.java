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
import za.co.handyflow.platform.billing.invoicing.PriceHolds;
import za.co.handyflow.platform.shared.RateLimiter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Making customers pay more is for the people who may approve prices; whoever only proposes them can look. */
@WebMvcTest(AdminPriceHoldController.class)
@Import(WebMvcTestSecuritySupport.class)
class AdminPriceHoldControllerTest {

    static final UUID ADMIN = UUID.fromString("33333333-3333-4333-8333-333333333333");
    static final Actor ME = new Actor(ADMIN, "a@handyflow.co.za");
    static final String BASE = "/api/v1/admin/billing/price-holds", BODY = "{\"from\":\"2027-05-01\",\"newPrice\":399.00}";

    @Autowired MockMvc mvc;
    @Autowired AdminTokenService tokens;
    @Autowired RateLimiter rateLimiter;
    @MockitoBean PriceHolds holds;

    @BeforeEach void sessions() {
        when(rateLimiter.tryConsume(anyString(), anyInt(), anyLong())).thenReturn(true);
        when(tokens.read(anyString())).thenReturn(Optional.empty());
        for (String role : new String[]{"SUPERADMIN", "COMMERCIAL"}) when(tokens.read(role)).thenReturn(Optional.of(new Session(ADMIN, State.AUTHENTICATED, role, ME.email(), "A")));
        when(holds.list()).thenReturn(List.of());
    }

    private static MockHttpServletRequestBuilder as(String token, MockHttpServletRequestBuilder r) { return r.header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON); }

    @Test @DisplayName("Looking needs the billing right, ending a held price the right to approve prices")
    void whoMayDoWhat() throws Exception {
        mvc.perform(as("a-company-token", get(BASE))).andExpect(status().is4xxClientError());
        mvc.perform(as("COMMERCIAL", get(BASE))).andExpect(status().isOk());
        mvc.perform(as("COMMERCIAL", get(BASE + "/fuel/notice"))).andExpect(status().isForbidden());
        for (String act : new String[]{"/fuel/end", "/fuel/withdraw"}) mvc.perform(as("COMMERCIAL", post(BASE + act)).content(BODY)).andExpect(status().isForbidden());
        verify(holds, never()).end(any(), any(), any(), any());
    }

    @Test @DisplayName("The day and the price that was on the screen are passed on, and both are needed")
    void theRequest() throws Exception {
        mvc.perform(as("SUPERADMIN", post(BASE + "/fuel/end")).content(BODY)).andExpect(status().isOk());
        verify(holds).end("fuel", LocalDate.parse("2027-05-01"), new BigDecimal("399.00"), ME);
        mvc.perform(as("SUPERADMIN", post(BASE + "/fuel/end")).content("{\"from\":\"2027-05-01\"}")).andExpect(status().is4xxClientError());
    }
}
