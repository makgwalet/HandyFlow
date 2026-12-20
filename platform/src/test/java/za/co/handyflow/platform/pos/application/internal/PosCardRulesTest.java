package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static za.co.handyflow.platform.pos.application.internal.PosCardRules.*;

class PosCardRulesTest {

    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private final Instant now = Instant.parse("2026-12-17T08:00:00Z");
    private final UUID card = UUID.randomUUID(), sale = UUID.randomUUID();

    @Test void theBalanceIsTheSumOfTheEntries() {
        List<Entry> ledger = List.of(issue(d("200"), sale, card), new Entry(ACTIVATE, BigDecimal.ZERO, "a"), redeem(d("75.50"), UUID.randomUUID(), card));
        assertThat(balance(ledger)).isEqualByComparingTo("124.50");
        assertThat(balance(List.of())).isEqualByComparingTo("0");
    }

    @Test void aRetryIsRecognisedByItsKey() {
        var r = redeem(d("10"), sale, card);
        assertThat(alreadyDone(List.of(r), key(REDEEM, sale, card))).isTrue();
        assertThat(alreadyDone(List.of(r), key(REDEEM, UUID.randomUUID(), card))).isFalse();
        assertThat(alreadyDone(List.of(r), key(RETURN_TO_CARD, sale, card))).isFalse();
    }

    @Test void aCardIsSpendableOnlyWhenActiveAndNotPastItsExpiry() {
        assertThat(spendableProblem(ACTIVE, null, now)).isNull();
        assertThat(spendableProblem(ACTIVE, now.plusSeconds(1), now)).isNull();
        assertThat(spendableProblem(ACTIVE, now, now)).isEqualTo("This card has expired");          // at the moment of expiry
        assertThat(spendableProblem(ACTIVE, now.minusSeconds(1), now)).isEqualTo("This card has expired");
        assertThat(spendableProblem(PENDING, null, now)).contains("not been activated");
        assertThat(spendableProblem(CANCELLED, null, now)).contains("cancelled");
        assertThat(spendableProblem(EXPIRED, null, now)).contains("expired");
        assertThat(spendableProblem("ODD", null, now)).isNotNull();
    }

    @Test void partialRedemptionIsAllowedAndMoreThanTheBalanceIsRefused() {
        assertThat(redeemProblem(ACTIVE, null, now, d("100"), d("30"))).isNull();
        assertThat(redeemProblem(ACTIVE, null, now, d("100"), d("100"))).isNull();
        assertThat(redeemProblem(ACTIVE, null, now, d("100"), d("100.01"))).contains("less than that");
        assertThat(redeemProblem(ACTIVE, null, now, d("100"), BigDecimal.ZERO)).contains("more than zero");
        assertThat(redeemProblem(ACTIVE, null, now, d("100"), d("-5"))).contains("more than zero");
        assertThat(redeemProblem(CANCELLED, null, now, d("100"), d("5"))).contains("cancelled");
    }

    @Test void theBalanceNeverGoesNegativeWhateverHappensInASequence() {
        List<Entry> ledger = new ArrayList<>(List.of(issue(d("50"), sale, card)));
        for (int i = 0; i < 20; i++) {
            BigDecimal ask = d("12.00");
            if (redeemProblem(ACTIVE, null, now, balance(ledger), ask) == null) ledger.add(redeem(ask, UUID.randomUUID(), card));
            assertThat(balance(ledger).signum()).isGreaterThanOrEqualTo(0);
        }
        assertThat(balance(ledger)).isEqualByComparingTo("2.00");
    }

    @Test void onlyWhatTheSaleTookFromTheCardMayGoBack() {
        assertThat(returnProblem(ACTIVE, d("40"), BigDecimal.ZERO, d("40"))).isNull();
        assertThat(returnProblem(ACTIVE, d("40"), d("15"), d("25"))).isNull();
        assertThat(returnProblem(ACTIVE, d("40"), d("15"), d("25.01"))).contains("Only 25");
        assertThat(returnProblem(ACTIVE, d("40"), d("40"), d("1"))).contains("Only 0");
        assertThat(returnProblem(CANCELLED, d("40"), BigDecimal.ZERO, d("10"))).contains("store credit");
        assertThat(returnProblem(EXPIRED, d("40"), BigDecimal.ZERO, d("10"))).contains("store credit");
    }

    @Test void cancellingNeedsAReasonAndTakesOffExactlyWhatRemains() {
        assertThat(cancelProblem(ACTIVE, " ")).isNotNull();
        assertThat(cancelProblem(ACTIVE, "Lost card")).isNull();
        assertThat(cancelProblem(CANCELLED, "x")).contains("already cancelled");
        assertThat(cancelProblem(EXPIRED, "x")).contains("already expired");
        List<Entry> ledger = new ArrayList<>(List.of(issue(d("200"), sale, card), redeem(d("60"), UUID.randomUUID(), card)));
        ledger.add(cancel(balance(ledger), card));
        assertThat(balance(ledger)).isEqualByComparingTo("0");
        assertThat(ledger.get(2).amount()).isEqualByComparingTo("-140");        // reported as cancelled, not silently dropped
    }

    @Test void nothingExpiresWithoutAnExpiryDate() {
        assertThat(dueToExpire(ACTIVE, null, now)).isFalse();
        assertThat(dueToExpire(ACTIVE, now.plusSeconds(1), now)).isFalse();
        assertThat(dueToExpire(ACTIVE, now, now)).isTrue();
        assertThat(dueToExpire(CANCELLED, now.minusSeconds(5), now)).isFalse();
        assertThat(dueToExpire(EXPIRED, now.minusSeconds(5), now)).isFalse();
        assertThat(dueToExpire(PENDING, now.minusSeconds(5), now)).isFalse();
        assertThat(expire(d("33.30"), card).amount()).isEqualByComparingTo("-33.30");
    }

    @Test void anAdjustmentNeedsAReasonAnotherApproverAndCannotGoBelowZero() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        assertThat(adjustProblem(d("10"), d("5"), "Goodwill", a, b)).isNull();
        assertThat(adjustProblem(d("-5"), d("5"), "Error", a, b)).isNull();
        assertThat(adjustProblem(d("-5.01"), d("5"), "Error", a, b)).contains("below zero");
        assertThat(adjustProblem(BigDecimal.ZERO, d("5"), "x", a, b)).contains("not be zero");
        assertThat(adjustProblem(d("1"), d("5"), " ", a, b)).contains("why");
        assertThat(adjustProblem(d("1"), d("5"), "x", a, a)).contains("Someone else");
        assertThat(adjustProblem(d("1"), d("5"), "x", a, null)).contains("Someone else");
    }

    @Test void issueNeedsAPositiveValueAndStoreCreditNeedsACustomer() {
        UUID c = UUID.randomUUID();
        assertThat(issueProblem(GIFT_CARD, d("100"), null, null, null, null)).isNull();
        assertThat(issueProblem(STORE_CREDIT, d("100"), null, null, null, null)).contains("customer");
        assertThat(issueProblem(STORE_CREDIT, d("100"), c, null, null, null)).isNull();
        assertThat(issueProblem(GIFT_CARD, BigDecimal.ZERO, null, null, null, null)).contains("more than zero");
        assertThat(issueProblem(GIFT_CARD, d("-1"), null, null, null, null)).contains("more than zero");
        assertThat(issueProblem("VOUCHER", d("10"), null, null, null, null)).contains("Choose");
        assertThat(issueProblem(GIFT_CARD, d("10.005"), null, null, null, null)).contains("two decimals");
        assertThat(issueProblem(GIFT_CARD, d("10.50"), null, null, null, null)).isNull();
    }

    @Test void theOwnersLimitsAreHonouredAndAbsentLimitsMeanNone() {
        assertThat(issueProblem(GIFT_CARD, d("501"), null, d("500"), null, null)).contains("most one card");
        assertThat(issueProblem(GIFT_CARD, d("500"), null, d("500"), null, null)).isNull();
        assertThat(issueProblem(GIFT_CARD, d("100"), null, null, d("1000"), d("901"))).contains("daily limit");
        assertThat(issueProblem(GIFT_CARD, d("100"), null, null, d("1000"), d("900"))).isNull();
        assertThat(issueProblem(GIFT_CARD, d("999999"), null, null, null, null)).isNull();
    }

    @Test void aGeneratedCodeIsWellFormedAndNeverLooksLikeACardNumber() {
        var rnd = new SecureRandom();
        for (int i = 0; i < 2000; i++) {
            String code = generateCode(rnd);
            assertThat(code).matches("GC-[0-9A-HJKMNP-TV-Z]{4}-[0-9A-HJKMNP-TV-Z]{4}-[0-9A-HJKMNP-TV-Z]{4}");
            assertThat(wellFormed(code)).isTrue();
            assertThat(PosSaleRules.looksLikeCardNumber(code)).as(code).isFalse();
        }
    }

    @Test void theSameCodeTypedDifferentlyIsTheSameCode() {
        assertThat(normalise("gc 7k2m-q9xd 4t8b")).isEqualTo("GC7K2MQ9XD4T8B");
        assertThat(normalise("GC-7K2M-Q9XD-4T8B")).isEqualTo(normalise("gc7k2mq9xd4t8b"));
        assertThat(normalise("GC-7K2M-Q9XD-4TOB")).isEqualTo("GC7K2MQ9XD4T0B");   // O read as zero
        assertThat(normalise(null)).isEmpty();
        assertThat(wellFormed("GC-7K2M-Q9XD-4T8B")).isTrue();
        assertThat(wellFormed("GC-7K2M-Q9XD-4T8")).isFalse();
        assertThat(wellFormed("XX-7K2M-Q9XD-4T8B")).isFalse();
        assertThat(wellFormed("GC-7K2M-Q9XD-4T8U")).isFalse();                       // U is not in the alphabet
        assertThat(wellFormed(null)).isFalse();
    }

    @Test void onlyAKeyedHashAndTheLastFourAreKept() {
        byte[] secret = "tenant-secret".getBytes();
        String h = hash("GC-7K2M-Q9XD-4T8B", secret);
        assertThat(h).hasSize(64).doesNotContain("7K2M");
        assertThat(hash("gc 7k2m q9xd 4t8b", secret)).isEqualTo(h);                  // typing style does not matter
        assertThat(hash("GC-7K2M-Q9XD-4T8C", secret)).isNotEqualTo(h);
        assertThat(hash("GC-7K2M-Q9XD-4T8B", "other".getBytes())).isNotEqualTo(h);   // without the secret the hash is useless
        assertThat(lastFour("GC-7K2M-Q9XD-4T8B")).isEqualTo("4T8B");
        assertThat(mask("4T8B")).isEqualTo("GC-••••-••••-4T8B").doesNotContain("7K2M");
    }

    @Test void wrongCodesLockTheCardForAPeriodAndAHitClearsTheCount() {
        var lock = Duration.ofMinutes(15);
        var s = new LookupState(0, null);
        s = afterMiss(s, 3, lock, now);
        s = afterMiss(s, 3, lock, now);
        assertThat(s.failures()).isEqualTo(2);
        assertThat(lookupAllowed(s.lockedUntil(), now)).isTrue();
        s = afterMiss(s, 3, lock, now);                                              // the third miss locks it
        assertThat(s.lockedUntil()).isEqualTo(now.plus(lock));
        assertThat(lookupAllowed(s.lockedUntil(), now.plusSeconds(60))).isFalse();
        assertThat(lookupAllowed(s.lockedUntil(), now.plus(lock))).isTrue();         // for a period, not for ever
        assertThat(s.failures()).isEqualTo(0);
        assertThat(afterHit()).isEqualTo(new LookupState(0, null));
    }

    @Test void cardsCannotBeTurnedOnWithoutTheOwnersLockNumbers() {
        assertThat(settingsProblem(false, null, null, null, null, null)).isNull();
        assertThat(settingsProblem(true, null, null, null, null, null)).contains("before turning gift cards on");
        assertThat(settingsProblem(true, 5, null, null, null, null)).isNotNull();
        assertThat(settingsProblem(true, 5, 15, null, null, null)).isNull();
        assertThat(settingsProblem(true, 0, 15, null, null, null)).contains("at least 1");
        assertThat(settingsProblem(true, 5, 0, null, null, null)).contains("at least 1");
        assertThat(settingsProblem(true, 5, 15, d("500"), d("400"), null)).contains("cannot be above");
        assertThat(settingsProblem(true, 5, 15, d("500"), d("5000"), 36)).isNull();
        assertThat(settingsProblem(true, 5, 15, null, null, 35)).contains("between 36 and 120");
        assertThat(PosCardRules.effectiveExpiryMonths(12)).isEqualTo(36);
        assertThat(PosCardRules.effectiveExpiryMonths(48)).isEqualTo(48);
        assertThat(PosCardRules.effectiveExpiryMonths(null)).isNull();
        assertThat(settingsProblem(true, 5, 15, d("-1"), null, null)).isNotNull();
        assertThat(settingsProblem(true, 5, 15, null, null, 0)).contains("between 36 and 120");
        assertThat(settingsProblem(true, 5, 15, null, null, 121)).contains("between 36 and 120");
    }

    @Test void aCardCanBePaidForInCashByCardOrByEftOnly() {
        assertThat(saleProblem("CASH", d("100"), d("100"), null)).isNull();
        assertThat(saleProblem("CASH", d("100"), d("99.99"), null)).contains("less than");
        assertThat(saleProblem("CASH", d("100"), null, null)).contains("less than");
        assertThat(saleProblem("CARD", d("100"), null, "AUTH123")).isNull();
        assertThat(saleProblem("EFT", d("100"), null, "REF-9")).isNull();
        assertThat(saleProblem("CARD", d("100"), null, " ")).contains("approval or reference");
        assertThat(saleProblem("CARD", d("100"), null, "4111 1111 1111 1111")).contains("looks like a card number");
        assertThat(saleProblem("ACCOUNT", d("100"), null, "x")).contains("cash, by card or by EFT");
        assertThat(saleProblem("VOUCHER", d("100"), null, "x")).isNotNull();
        assertThat(saleProblem("SPLIT", d("100"), null, "x")).isNotNull();
        assertThat(saleProblem(null, d("100"), null, "x")).isNotNull();
        assertThat(saleProblem("CASH", BigDecimal.ZERO, d("5"), null)).contains("more than zero");
    }

    @Test void changeIsGivenOnlyOnCash() {
        assertThat(change("CASH", d("80"), d("100"))).isEqualByComparingTo("20");
        assertThat(change("CASH", d("80"), d("80"))).isEqualByComparingTo("0");
        assertThat(change("CARD", d("80"), null)).isEqualByComparingTo("0");
    }

    @Test void aReturnIsSpreadOverTheCardsNeverBeyondWhatEachPaid() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        var shares = List.of(new Share(a, d("30")), new Share(b, d("50")));
        var r = allocateReturn(shares, d("70"));
        assertThat(r.parts()).containsExactly(new Part(a, d("30")), new Part(b, d("40")));
        assertThat(r.leftover()).isEqualByComparingTo("0");
        var over = allocateReturn(shares, d("100"));
        assertThat(over.leftover()).isEqualByComparingTo("20");
        assertThat(over.parts().stream().map(Part::amount).reduce(BigDecimal.ZERO, BigDecimal::add)).isEqualByComparingTo("80");
        assertThat(allocateReturn(List.of(new Share(a, d("0"))), d("10")).leftover()).isEqualByComparingTo("10");
        assertThat(allocateReturn(List.of(), d("10")).leftover()).isEqualByComparingTo("10");
        assertThat(allocateReturn(shares, d("10")).parts()).containsExactly(new Part(a, d("10")));
    }

    @Test void moneyDoesNotGoBackOntoACancelledExpiredOrLapsedCard() {
        assertThat(returnableProblem(ACTIVE, null, now)).isNull();
        assertThat(returnableProblem(ACTIVE, now.plusSeconds(1), now)).isNull();
        assertThat(returnableProblem(ACTIVE, now, now)).contains("expired");
        assertThat(returnableProblem(CANCELLED, null, now)).isNotNull();
        assertThat(returnableProblem(EXPIRED, null, now)).isNotNull();
    }

    @Test void storeCreditIsOnlyForACompletedStoreCreditRefundOfACustomer() {
        UUID c = UUID.randomUUID();
        assertThat(storeCreditProblem(true, true, "STORE_CREDIT", c, d("80"))).isNull();
        assertThat(storeCreditProblem(false, true, "STORE_CREDIT", c, d("80"))).contains("refund");
        assertThat(storeCreditProblem(true, false, "STORE_CREDIT", c, d("80"))).contains("not completed");
        assertThat(storeCreditProblem(true, true, "CASH", c, d("80"))).contains("not given as store credit");
        assertThat(storeCreditProblem(true, true, "STORE_CREDIT", null, d("80"))).contains("customer");
        assertThat(storeCreditProblem(true, true, "STORE_CREDIT", c, BigDecimal.ZERO)).contains("nothing");
    }

    @Test void onlyAnActiveInDateCardWithSomethingOnItCanBeReplacedAndNeedsAReason() {
        assertThat(reissueProblem(ACTIVE, null, now, d("50"), "Lost")).isNull();
        assertThat(reissueProblem(ACTIVE, now.plusSeconds(1), now, d("50"), "Lost")).isNull();
        assertThat(reissueProblem(PENDING, null, now, d("50"), "Lost")).contains("active");
        assertThat(reissueProblem(CANCELLED, null, now, d("50"), "Lost")).contains("active");
        assertThat(reissueProblem(ACTIVE, now, now, d("50"), "Lost")).contains("expired");
        assertThat(reissueProblem(ACTIVE, null, now, BigDecimal.ZERO, "Lost")).contains("nothing left");
        assertThat(reissueProblem(ACTIVE, null, now, d("50"), " ")).contains("why");
    }

    @Test void theLiabilityProofIsZeroWhenTheEntriesAddUpToTheBalances() {
        var byType = new java.util.LinkedHashMap<String, BigDecimal>();
        byType.put(ISSUE, d("500")); byType.put(REDEEM, d("-120")); byType.put(RETURN_TO_CARD, d("20")); byType.put(ADJUST, d("5"));
        byType.put(EXPIRE, d("-30")); byType.put(CANCEL, d("-75")); byType.put(ACTIVATE, BigDecimal.ZERO);
        assertThat(reconcileDifference(byType, d("300"))).isEqualByComparingTo("0");
        assertThat(reconcileDifference(byType, d("299.99"))).isEqualByComparingTo("0.01");     // a cent out shows
        assertThat(reconcileDifference(new java.util.HashMap<>(), BigDecimal.ZERO)).isEqualByComparingTo("0");
        assertThat(lastFourOfMask("GC-••••-••••-4T8B")).isEqualTo("4T8B");
    }

    @Test void anAdjustmentRequestNeedsAnActiveCardAReasonAndASaneChange() {
        BigDecimal bal = new BigDecimal("100.00"), max = new BigDecimal("500");
        assertThat(adjustRequestProblem(new BigDecimal("25.50"), bal, ACTIVE, "Till error", max)).isNull();
        assertThat(adjustRequestProblem(new BigDecimal("-100.00"), bal, ACTIVE, "Till error", max)).isNull();           // down to exactly zero is fine
        assertThat(adjustRequestProblem(new BigDecimal("5"), bal, PENDING, "x", max)).contains("active");
        assertThat(adjustRequestProblem(new BigDecimal("5"), bal, CANCELLED, "x", max)).contains("active");
        assertThat(adjustRequestProblem(BigDecimal.ZERO, bal, ACTIVE, "x", max)).contains("zero");
        assertThat(adjustRequestProblem(null, bal, ACTIVE, "x", max)).contains("zero");
        assertThat(adjustRequestProblem(new BigDecimal("1.234"), bal, ACTIVE, "x", max)).contains("two decimals");
        assertThat(adjustRequestProblem(new BigDecimal("5"), bal, ACTIVE, " ", max)).contains("why");
        assertThat(adjustRequestProblem(new BigDecimal("5"), bal, ACTIVE, "x".repeat(201), max)).contains("200");
        assertThat(adjustRequestProblem(new BigDecimal("500.01"), bal, ACTIVE, "x", max)).contains("more than");
        assertThat(adjustRequestProblem(new BigDecimal("500.01"), bal, ACTIVE, "x", null)).isNull();                    // no limit set
        assertThat(adjustRequestProblem(new BigDecimal("-100.01"), bal, ACTIVE, "x", max)).contains("below zero");
    }

    @Test void onlyAnotherPersonMayDecideAPendingRequest() {
        UUID asker = UUID.randomUUID(), other = UUID.randomUUID();
        assertThat(decideProblem(ADJ_PENDING, asker, other)).isNull();
        assertThat(decideProblem(ADJ_PENDING, asker, asker)).contains("Someone else");
        assertThat(decideProblem(ADJ_PENDING, asker, null)).contains("Someone else");
        assertThat(decideProblem(ADJ_APPROVED, asker, other)).contains("already been decided");
        assertThat(decideProblem(ADJ_REJECTED, asker, other)).contains("already been decided");
        UUID id = UUID.fromString("00000000-0000-0000-0000-0000000000ab");
        assertThat(adjustKey(id)).isEqualTo("ADJUST:" + id);
    }
}
