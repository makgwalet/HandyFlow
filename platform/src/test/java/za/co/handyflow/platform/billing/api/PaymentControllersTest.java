package za.co.handyflow.platform.billing.api;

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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import za.co.handyflow.platform.WebMvcTestSecuritySupport;
import za.co.handyflow.platform.admin.application.internal.AdminTokenService;
import za.co.handyflow.platform.admin.application.internal.AdminTokenService.Session;
import za.co.handyflow.platform.admin.application.internal.AdminTokenService.State;
import za.co.handyflow.platform.billing.invoicing.CardCollection;
import za.co.handyflow.platform.payments.Payments;
import za.co.handyflow.platform.payments.api.PaymentEventsPublicController;
import za.co.handyflow.platform.payments.application.internal.PaymentEvents;
import za.co.handyflow.platform.payments.application.internal.PaymentEvents.Result;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.RateLimiter;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Who may do what with card payments, and what the public address answers. */
@WebMvcTest({CardController.class, AdminPaymentsController.class, PaymentEventsPublicController.class})
@Import(WebMvcTestSecuritySupport.class)
class PaymentControllersTest {

    static final UUID TENANT = UUID.fromString(WebMvcTestSecuritySupport.TEST_TENANT_ID), X = UUID.fromString("55555555-5555-4555-8555-555555555555"), ADMIN = UUID.fromString("33333333-3333-4333-8333-333333333333");
    static final String CARD = "/api/v1/billing/card", STAFF = "/api/v1/admin", HOOK = "/api/v1/public/provider-payments/paystack";

    @Autowired MockMvc mvc;
    @Autowired AdminTokenService tokens;
    @Autowired RateLimiter rateLimiter;
    @MockitoBean Payments payments;
    @MockitoBean CardCollection collection;
    @MockitoBean PaymentEvents events;

    @BeforeEach void sessions() {
        when(rateLimiter.tryConsume(anyString(), anyInt(), anyLong())).thenReturn(true);
        when(tokens.read(anyString())).thenReturn(Optional.empty());
        for (String role : new String[]{"FINANCE", "READ_ONLY"}) when(tokens.read(role)).thenReturn(Optional.of(new Session(ADMIN, State.AUTHENTICATED, role, "a@handyflow.co.za", "A")));
    }

    private static MockHttpServletRequestBuilder as(String token, MockHttpServletRequestBuilder r) { return r.header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON); }

    @Test @DisplayName("Without a sign-in nothing opens")
    void needsASignIn() throws Exception {
        mvc.perform(get(CARD)).andExpect(status().is4xxClientError());
        mvc.perform(post(CARD + "/session").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().is4xxClientError());
        mvc.perform(post(STAFF + "/invoices/" + X + "/charge")).andExpect(status().is4xxClientError());
        verifyNoInteractions(payments, collection);
    }

    @Test @WithMockUser(authorities = "BILLING_READ")
    @DisplayName("Looking only: the card can be seen and a payment checked, not paid or removed; the company comes from the token")
    void lookingOnly() throws Exception {
        when(payments.available()).thenReturn(true);
        when(payments.method(TENANT)).thenReturn(new Payments.Method(X, "visa", "4081", Instant.EPOCH));
        mvc.perform(get(CARD)).andExpect(status().isOk()).andExpect(jsonPath("$.data.method.last4").value("4081"));
        when(payments.check(TENANT, "hf-1")).thenThrow(new HandyFlowException("Not found", HttpStatus.NOT_FOUND, "NOT_FOUND"));
        mvc.perform(post(CARD + "/payments/hf-1/check")).andExpect(status().isNotFound());
        mvc.perform(post(CARD + "/session").contentType(MediaType.APPLICATION_JSON).content("{\"consent\":true}")).andExpect(status().isForbidden());
        mvc.perform(delete(CARD + "/" + X)).andExpect(status().isForbidden());
    }

    @Test @DisplayName("READ_ONLY staff can look and not act; the person signed in is the one recorded")
    void staff() throws Exception {
        mvc.perform(as("READ_ONLY", get(STAFF + "/payment-reviews"))).andExpect(status().isOk());
        for (String act : new String[]{"/invoices/" + X + "/charge", "/payments/" + X + "/refunds", "/refunds/" + X + "/approve", "/refunds/" + X + "/reject", "/payment-reviews/" + X + "/close"})
            mvc.perform(as("READ_ONLY", post(STAFF + act)).content("{}")).andExpect(status().isForbidden());
        when(payments.decideRefund(any(), anyBoolean(), any(), any())).thenReturn("PENDING");
        mvc.perform(as("FINANCE", post(STAFF + "/refunds/" + X + "/approve"))).andExpect(status().isOk());
        verify(payments).decideRefund(X, true, ADMIN, "a@handyflow.co.za");
    }

    @Test @DisplayName("The public address: 200 stored or repeated, 401 not genuine, 404 off, 413 too large or empty; never a body")
    void publicAddress() throws Exception {
        when(events.receive(eq("paystack"), any(), any())).thenReturn(Result.STORED, Result.REPEAT, Result.NOT_GENUINE, Result.OFF);
        for (int code : new int[]{200, 200, 401, 404}) mvc.perform(post(HOOK).contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().is(code)).andExpect(content().string(""));
        mvc.perform(post(HOOK)).andExpect(status().is(413));
        mvc.perform(post(HOOK).content(new byte[262_145])).andExpect(status().is(413));
    }
}
