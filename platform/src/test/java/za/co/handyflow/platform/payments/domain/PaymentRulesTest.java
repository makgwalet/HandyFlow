package za.co.handyflow.platform.payments.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.payments.PaymentProvider.Outcome;
import za.co.handyflow.platform.payments.PaymentProvider.State;
import za.co.handyflow.platform.payments.domain.PaymentRules.Decision;
import za.co.handyflow.platform.payments.domain.PaymentRules.Expected;
import za.co.handyflow.platform.payments.domain.PaymentRules.Step;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PaymentRulesTest {

    static final Map<String, String> OURS = Map.of("payment", "p1", "company", "t1", "for", "INVOICE:i1");

    static Expected asked(String status, int minutes) { return new Expected(status, new BigDecimal("155.80"), "ZAR", false, OURS, Duration.ofMinutes(minutes)); }
    static Outcome paid(String amount, String currency, boolean live, Map<String, String> meta) { return new Outcome(State.SUCCEEDED, new BigDecimal(amount), currency, live, meta, null, null, null); }
    static Decision decide(String status, Outcome o) { return PaymentRules.decide(asked(status, 1), o); }

    @Test @DisplayName("A confirmed success pays from every open state, and after a failure")
    void success() {
        for (String s : new String[]{"CREATED", "PENDING", "UNKNOWN", "FAILED"}) assertEquals(Step.SUCCEED, decide(s, paid("155.80", "ZAR", false, OURS)).step());
        assertEquals(Step.SUCCEED, decide("CREATED", paid("155.8", "ZAR", false, OURS)).step());
    }

    @Test @DisplayName("A success is final: a repeat, a late failure or a late pending changes nothing")
    void successIsFinal() {
        for (String s : new String[]{"SUCCEEDED", "REVIEW"}) {
            assertEquals(Step.NOTHING, decide(s, paid("155.80", "ZAR", false, OURS)).step());
            for (State x : new State[]{State.FAILED, State.PENDING, State.NOT_FOUND}) assertEquals(Step.NOTHING, decide(s, Outcome.of(x, null)).step());
        }
    }

    @Test @DisplayName("Another amount, currency, mode, company or invoice goes to a person")
    void doesNotFit() {
        assertEquals("WRONG_AMOUNT", decide("CREATED", paid("155.79", "ZAR", false, OURS)).reason());
        assertEquals("WRONG_AMOUNT", decide("CREATED", paid("155.80", "NGN", false, OURS)).reason());
        assertEquals("WRONG_MODE", decide("CREATED", paid("155.80", "ZAR", true, OURS)).reason());
        assertEquals("NOT_OURS", decide("CREATED", paid("155.80", "ZAR", false, Map.of("payment", "p1", "company", "t2", "for", "INVOICE:i1"))).reason());
        assertEquals("NOT_OURS", decide("CREATED", paid("155.80", "ZAR", false, Map.of())).reason());
    }

    @Test @DisplayName("Not known to the provider means failed only after 15 minutes, unfinished only after 24 hours")
    void waiting() {
        assertEquals(Step.NOTHING, PaymentRules.decide(asked("UNKNOWN", 15), Outcome.of(State.NOT_FOUND, null)).step());
        assertEquals(Step.FAIL, PaymentRules.decide(asked("UNKNOWN", 16), Outcome.of(State.NOT_FOUND, null)).step());
        assertEquals(Step.PENDING, PaymentRules.decide(asked("PENDING", 24 * 60), Outcome.of(State.PENDING, null)).step());
        assertEquals(Step.FAIL, PaymentRules.decide(asked("PENDING", 24 * 60 + 1), Outcome.of(State.PENDING, null)).step());
        assertEquals("Declined", decide("CREATED", Outcome.of(State.FAILED, "Declined")).reason());
    }
}
