package za.co.handyflow.platform.insurancebrokerage.domain.rules;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

class InsBrokRulesTest {

    private static final LocalDate D1 = LocalDate.of(2026, 1, 1), D2 = LocalDate.of(2027, 1, 1);

    private static String policy(String line, String freq, String sum, String prem, String excess, String rate, LocalDate s, LocalDate e) {
        return InsBrokRules.policyProblem(line, freq, d(sum), d(prem), d(excess), d(rate), s, e);
    }

    private static BigDecimal d(String v) { return v == null ? null : new BigDecimal(v); }

    @Test
    void aSensiblePolicyPasses() {
        assertThat(policy("MOTOR", "MONTHLY", "100000", "950.50", "2500", "12.5", D1, D2)).isNull();
        assertThat(policy("OTHER", null, null, null, null, null, null, null)).isNull();
    }

    @Test
    void aUnknownCoverOrFrequencyIsRefused() {
        assertThat(policy("WIDGETS", null, null, null, null, null, D1, D2)).isNotNull();
        assertThat(policy(null, null, null, null, null, null, D1, D2)).isNotNull();
        assertThat(policy("MOTOR", "WEEKLY", null, null, null, null, D1, D2)).isNotNull();
    }

    @Test
    void negativeMoneyIsRefused() {
        assertThat(policy("MOTOR", null, "-1", null, null, null, null, null)).isNotNull();
        assertThat(policy("MOTOR", null, null, "-0.01", null, null, null, null)).isNotNull();
        assertThat(policy("MOTOR", null, null, null, "-5", null, null, null)).isNotNull();
    }

    @Test
    void commissionRateStaysBetweenZeroAndAHundred() {
        assertThat(policy("MOTOR", null, null, null, null, "0", null, null)).isNull();
        assertThat(policy("MOTOR", null, null, null, null, "100", null, null)).isNull();
        assertThat(policy("MOTOR", null, null, null, null, "100.01", null, null)).isNotNull();
        assertThat(policy("MOTOR", null, null, null, null, "-0.5", null, null)).isNotNull();
    }

    @Test
    void theEndMustBeAfterTheStart() {
        assertThat(policy("MOTOR", null, null, null, null, null, D2, D1)).isNotNull();
        assertThat(policy("MOTOR", null, null, null, null, null, D1, D1)).isNotNull();
        assertThat(policy("MOTOR", null, null, null, null, null, D1, null)).isNull();
    }

    @Test
    void requirePolicyThrowsABadRequestStyleError() {
        assertThrows(IllegalArgumentException.class,
                () -> InsBrokRules.requirePolicy("MOTOR", null, d("-1"), null, null, null, null, null));
    }

    @Test
    void renewalFiguresAreChecked() {
        InsBrokRules.requireRenewal(d("0"), d("100"), D1, D2);
        assertThrows(IllegalArgumentException.class, () -> InsBrokRules.requireRenewal(null, d("-1"), D1, D2));
        assertThrows(IllegalArgumentException.class, () -> InsBrokRules.requireRenewal(d("-1"), d("1"), D1, D2));
        assertThrows(IllegalArgumentException.class, () -> InsBrokRules.requireRenewal(null, d("1"), D2, D1));
    }

    @Test
    void clientTypeAndDefaultRateAreChecked() {
        InsBrokRules.requireClient("INDIVIDUAL", d("10"));
        InsBrokRules.requireClient("COMMERCIAL", null);
        assertThrows(IllegalArgumentException.class, () -> InsBrokRules.requireClient("TRUST", null));
        assertThrows(IllegalArgumentException.class, () -> InsBrokRules.requireClient(null, null));
        assertThrows(IllegalArgumentException.class, () -> InsBrokRules.requireClient("INDIVIDUAL", d("101")));
    }

    @Test
    void aPaymentCannotExceedTheBalance() {
        assertThat(InsBrokRules.paymentProblem(d("500"), d("500"))).isNull();
        assertThat(InsBrokRules.paymentProblem(d("500"), d("0.01"))).isNull();
        assertThat(InsBrokRules.paymentProblem(d("500"), d("500.01"))).isNotNull();
        assertThat(InsBrokRules.paymentProblem(d("500"), d("0"))).isNotNull();
        assertThat(InsBrokRules.paymentProblem(d("500"), null)).isNotNull();
        assertThat(InsBrokRules.paymentProblem(d("0"), d("1"))).isNotNull();
        assertThrows(IllegalArgumentException.class, () -> InsBrokRules.requirePayment(d("10"), d("11")));
    }

    @Test
    void theChainRootIsTheFirstTerm() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID(), c = UUID.randomUUID();
        Map<UUID, UUID> renewalOf = Map.of(c, b, b, a);
        assertThat(InsBrokRules.chainRoot(c, renewalOf::get)).isEqualTo(a);
        assertThat(InsBrokRules.chainRoot(a, renewalOf::get)).isEqualTo(a);
    }

    @Test
    void aLoopInTheChainDoesNotHang() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        Map<UUID, UUID> loop = Map.of(a, b, b, a);
        assertThat(InsBrokRules.chainRoot(a, loop::get)).isNotNull();
    }

    @Test
    void noVatRateMeansNoVat() {
        assertThat(InsBrokRules.vat(d("1000"), null).compareTo(new BigDecimal("0"))).isEqualTo(0);
        assertThat(InsBrokRules.vat(d("1000"), d("0")).compareTo(new BigDecimal("0"))).isEqualTo(0);
        assertThat(InsBrokRules.vat(null, d("15")).compareTo(new BigDecimal("0"))).isEqualTo(0);
    }

    @Test
    void vatIsRoundedToTheCent() {
        assertThat(InsBrokRules.vat(d("100"), d("15")).compareTo(new BigDecimal("15.00"))).isEqualTo(0);
        assertThat(InsBrokRules.vat(d("33.33"), d("15")).compareTo(new BigDecimal("5.00"))).isEqualTo(0);
        assertThat(InsBrokRules.vat(d("0.10"), d("15")).compareTo(new BigDecimal("0.02"))).isEqualTo(0);
    }

    @Test
    void theVatRateIsKeptBetweenZeroAndAHundred() {
        InsBrokRules.requireVatRate(d("0"));
        InsBrokRules.requireVatRate(d("100"));
        assertThrows(IllegalArgumentException.class, () -> InsBrokRules.requireVatRate(null));
        assertThrows(IllegalArgumentException.class, () -> InsBrokRules.requireVatRate(d("-1")));
        assertThrows(IllegalArgumentException.class, () -> InsBrokRules.requireVatRate(d("100.5")));
    }

    private static InsBrokRules.AgreementRow ag(String line, LocalDate from, LocalDate to, String rate) {
        return new InsBrokRules.AgreementRow(line, from, to, d(rate));
    }

    @Test
    void anAgreementForTheExactCoverBeatsOneForAllCovers() {
        var rows = java.util.List.of(ag(null, D1, null, "10"), ag("MOTOR", D1, null, "15"));
        assertThat(InsBrokRules.agreementRate(rows, "MOTOR", D1.plusDays(5)).compareTo(d("15"))).isEqualTo(0);
        assertThat(InsBrokRules.agreementRate(rows, "HOME", D1.plusDays(5)).compareTo(d("10"))).isEqualTo(0);
    }

    @Test
    void anAgreementOnlyAppliesInsideItsDates() {
        var rows = java.util.List.of(ag("MOTOR", D1, D1.plusMonths(6), "12"));
        assertThat(InsBrokRules.agreementRate(rows, "MOTOR", D1.minusDays(1))).isNull();
        assertThat(InsBrokRules.agreementRate(rows, "MOTOR", D1)).isNotNull();
        assertThat(InsBrokRules.agreementRate(rows, "MOTOR", D1.plusMonths(6))).isNotNull();
        assertThat(InsBrokRules.agreementRate(rows, "MOTOR", D1.plusMonths(6).plusDays(1))).isNull();
    }

    @Test
    void aLaterStartWinsWhenTwoAgreementsCoverTheDay() {
        var rows = java.util.List.of(ag("MOTOR", D1, null, "10"), ag("MOTOR", D1.plusMonths(3), null, "14"));
        assertThat(InsBrokRules.agreementRate(rows, "MOTOR", D1.plusMonths(4)).compareTo(d("14"))).isEqualTo(0);
        assertThat(InsBrokRules.agreementRate(rows, "MOTOR", D1.plusMonths(1)).compareTo(d("10"))).isEqualTo(0);
    }

    @Test
    void theRateComesFromThePolicyThenTheAgreementThenTheClient() {
        assertThat(InsBrokRules.resolveExpectedRate(d("5"), d("10"), d("20")).source()).isEqualTo("POLICY");
        assertThat(InsBrokRules.resolveExpectedRate(null, d("10"), d("20")).source()).isEqualTo("AGREEMENT");
        assertThat(InsBrokRules.resolveExpectedRate(null, null, d("20")).source()).isEqualTo("CLIENT_DEFAULT");
        assertThat(InsBrokRules.resolveExpectedRate(null, null, null)).isNull();
        assertThat(InsBrokRules.resolveExpectedRate(d("0"), d("10"), null).source()).isEqualTo("POLICY");
    }

    @Test
    void expectedCommissionIsRoundedToTheCent() {
        assertThat(InsBrokRules.expectedAmount(d("1000"), d("12.5")).compareTo(d("125"))).isEqualTo(0);
        assertThat(InsBrokRules.expectedAmount(d("33.33"), d("12.5")).compareTo(d("4.17"))).isEqualTo(0);
        assertThat(InsBrokRules.expectedAmount(null, d("12.5")).compareTo(d("0"))).isEqualTo(0);
    }

    @Test
    void dateRangesOverlapOnASharedDay() {
        assertThat(InsBrokRules.overlaps(D1, D1.plusDays(10), D1.plusDays(10), null)).isTrue();
        assertThat(InsBrokRules.overlaps(D1, D1.plusDays(10), D1.plusDays(11), null)).isFalse();
        assertThat(InsBrokRules.overlaps(D1, null, D1.minusYears(1), D1.minusDays(1))).isFalse();
        assertThat(InsBrokRules.overlaps(D1, null, D1.plusYears(5), null)).isTrue();
    }

    @Test
    void anAgreementIsChecked() {
        InsBrokRules.requireAgreement(null, d("10"), D1, null);
        InsBrokRules.requireAgreement("MOTOR", d("0"), D1, D2);
        assertThrows(IllegalArgumentException.class, () -> InsBrokRules.requireAgreement("WIDGETS", d("10"), D1, null));
        assertThrows(IllegalArgumentException.class, () -> InsBrokRules.requireAgreement(null, d("101"), D1, null));
        assertThrows(IllegalArgumentException.class, () -> InsBrokRules.requireAgreement(null, null, D1, null));
        assertThrows(IllegalArgumentException.class, () -> InsBrokRules.requireAgreement(null, d("10"), null, null));
        assertThrows(IllegalArgumentException.class, () -> InsBrokRules.requireAgreement(null, d("10"), D2, D1));
    }

    private static InsBrokRules.MatchCandidate mc(UUID id, String pol, String outstanding) {
        return new InsBrokRules.MatchCandidate(id, pol, d(outstanding));
    }

    @Test
    void aStatementLineIsSuggestedOnlyWhenThePolicyNumberIsClear() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        var one = java.util.List.of(mc(a, "POL-1", "100"), mc(b, "POL-2", "50"));
        assertThat(InsBrokRules.suggestMatch("POL-1", d("100"), one)).isEqualTo(a);
        assertThat(InsBrokRules.suggestMatch("  pol-2 ", d("40"), one)).isEqualTo(b);
        assertThat(InsBrokRules.suggestMatch("POL-9", d("100"), one)).isNull();
        assertThat(InsBrokRules.suggestMatch(null, d("100"), one)).isNull();
        assertThat(InsBrokRules.suggestMatch("  ", d("100"), one)).isNull();
    }

    @Test
    void aSharedPolicyNumberIsSuggestedOnlyWhenOneAmountFits() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        var two = java.util.List.of(mc(a, "POL-1", "100"), mc(b, "POL-1", "60"));
        assertThat(InsBrokRules.suggestMatch("POL-1", d("60"), two)).isEqualTo(b);
        assertThat(InsBrokRules.suggestMatch("POL-1", d("75"), two)).isNull();
        var same = java.util.List.of(mc(a, "POL-1", "100"), mc(b, "POL-1", "100"));
        assertThat(InsBrokRules.suggestMatch("POL-1", d("100"), same)).isNull();
    }

    @Test
    void theDifferenceIsReceivedMinusExpected() {
        assertThat(InsBrokRules.difference(d("100"), d("90")).compareTo(d("-10"))).isEqualTo(0);
        assertThat(InsBrokRules.difference(d("100"), d("110")).compareTo(d("10"))).isEqualTo(0);
        assertThat(InsBrokRules.difference(null, d("5")).compareTo(d("5"))).isEqualTo(0);
        assertThat(InsBrokRules.difference(d("100"), null).compareTo(d("-100"))).isEqualTo(0);
    }

    @Test
    void aStatementAndItsLinesAreChecked() {
        InsBrokRules.requireStatement("STM-1", D1, null, null);
        assertThrows(IllegalArgumentException.class, () -> InsBrokRules.requireStatement(" ", D1, null, null));
        assertThrows(IllegalArgumentException.class, () -> InsBrokRules.requireStatement("S", null, null, null));
        assertThrows(IllegalArgumentException.class, () -> InsBrokRules.requireStatement("S", D1, D2, D1));
        assertThrows(IllegalArgumentException.class, () -> InsBrokRules.requireStatement("x".repeat(61), D1, null, null));
        InsBrokRules.requireStatementLine("POL-1", "Premium", d("10"));
        InsBrokRules.requireStatementLine(null, null, d("-10"));
        assertThrows(IllegalArgumentException.class, () -> InsBrokRules.requireStatementLine("POL", null, d("0")));
        assertThrows(IllegalArgumentException.class, () -> InsBrokRules.requireStatementLine("POL", null, null));
    }

    @Test
    void aClawbackNeedsAnAmountAReasonAndStaysWithinWhatWasExpected() {
        InsBrokRules.requireClawback(d("40"), "Cancelled in month 3", d("0"), d("100"));
        InsBrokRules.requireClawback(d("60"), "Second part", d("40"), d("100"));
        assertThrows(IllegalArgumentException.class, () -> InsBrokRules.requireClawback(d("61"), "x", d("40"), d("100")));
        assertThrows(IllegalArgumentException.class, () -> InsBrokRules.requireClawback(d("0"), "x", null, d("100")));
        assertThrows(IllegalArgumentException.class, () -> InsBrokRules.requireClawback(null, "x", null, d("100")));
        assertThrows(IllegalArgumentException.class, () -> InsBrokRules.requireClawback(d("1"), "  ", null, d("100")));
        assertThrows(IllegalArgumentException.class, () -> InsBrokRules.requireClawback(d("1"), "x".repeat(201), null, d("100")));
        assertThrows(IllegalArgumentException.class, () -> InsBrokRules.requireClawback(d("1"), "x", null, null));
    }

    @Test
    void netExpectedIsWhatIsLeftAfterClawbacks() {
        assertThat(InsBrokRules.netExpected(d("100"), d("40")).compareTo(d("60"))).isEqualTo(0);
        assertThat(InsBrokRules.netExpected(d("100"), null).compareTo(d("100"))).isEqualTo(0);
        assertThat(InsBrokRules.netExpected(null, null).compareTo(d("0"))).isEqualTo(0);
    }

    private static java.util.Map<String, Object> snap(Object premium, Object rate, Object email) {
        java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
        m.put("premium", premium);
        m.put("commission rate", rate);
        m.put("contact email", email);
        return m;
    }

    @Test
    void aChangeSummaryShowsOldAndNewValuesWhenAsked() {
        String s = InsBrokRules.changeSummary(snap(d("1000.00"), d("10"), "a@x"), snap(d("1200"), d("10.0"), "a@x"), true);
        assertThat(s).isEqualTo("premium 1000 → 1200");
        String two = InsBrokRules.changeSummary(snap(d("1000"), d("10"), null), snap(d("1000"), d("12.5"), null), true);
        assertThat(two).isEqualTo("commission rate 10 → 12.5");
        assertThat(InsBrokRules.changeSummary(snap(null, null, null), snap(d("5"), null, null), true)).isEqualTo("premium none → 5");
    }

    @Test
    void aChangeSummaryWithoutValuesNeverContainsThem() {
        String s = InsBrokRules.changeSummary(snap(d("1"), d("1"), "old@secret.example"), snap(d("1"), d("1"), "new@secret.example"), false);
        assertThat(s).isEqualTo("Changed: contact email");
        assertThat(s.contains("secret")).isFalse();
    }

    @Test
    void noChangeMeansNoSummary() {
        assertThat(InsBrokRules.changeSummary(snap(d("100"), d("10"), "a"), snap(d("100.00"), d("10.0"), "a"), true)).isNull();
    }

    @Test
    void aLongChangeSummaryIsCut() {
        java.util.Map<String, Object> a = new java.util.LinkedHashMap<>(), b = new java.util.LinkedHashMap<>();
        for (int i = 0; i < 60; i++) { a.put("field number " + i, "x"); b.put("field number " + i, "y"); }
        assertThat(InsBrokRules.changeSummary(a, b, true).length() <= 480).isTrue();
    }

    @Test
    void invoiceNumbersAreFivePaddedAndKeepGrowingPastFiveDigits() {
        assertThat(InsBrokRules.commissionInvoiceNumber(1)).isEqualTo("IB-CI-00001");
        assertThat(InsBrokRules.commissionInvoiceNumber(42)).isEqualTo("IB-CI-00042");
        assertThat(InsBrokRules.commissionInvoiceNumber(123456)).isEqualTo("IB-CI-123456");
    }

    @Test
    void adviserAccessLimitsOnlyWhenSwitchedOnAndNotAdmin() {
        java.util.UUID me = java.util.UUID.randomUUID(), other = java.util.UUID.randomUUID();
        assertThat(InsBrokRules.canSeeClient(false, false, me, other)).isTrue();   // switch off: no change
        assertThat(InsBrokRules.canSeeClient(true, true, me, other)).isTrue();     // admin sees all
        assertThat(InsBrokRules.canSeeClient(true, false, me, me)).isTrue();       // own client
        assertThat(InsBrokRules.canSeeClient(true, false, me, other)).isFalse();   // someone else's
        assertThat(InsBrokRules.canSeeClient(true, false, me, null)).isFalse();    // no adviser yet: admins only
        assertThat(InsBrokRules.canSeeClient(true, false, null, other)).isTrue();  // no signed-in person (scheduled job)
    }

    @Test
    void expiryRemindersGoOutAt30And14And7Days() {
        assertThat(InsBrokRules.dueReminderStage(31, null)).isNull();          // too early
        assertThat(InsBrokRules.dueReminderStage(30, null)).isEqualTo(30);
        assertThat(InsBrokRules.dueReminderStage(20, 30)).isNull();            // 30 already sent
        assertThat(InsBrokRules.dueReminderStage(14, 30)).isEqualTo(14);
        assertThat(InsBrokRules.dueReminderStage(10, 14)).isNull();
        assertThat(InsBrokRules.dueReminderStage(7, 14)).isEqualTo(7);
        assertThat(InsBrokRules.dueReminderStage(1, 7)).isNull();              // nothing after the last one
        assertThat(InsBrokRules.dueReminderStage(0, 14)).isEqualTo(7);         // expires today
        assertThat(InsBrokRules.dueReminderStage(-1, null)).isNull();          // already past
    }

    @Test
    void aPolicyFirstSeenLateGetsOneReminderForItsStageNotAll() {
        assertThat(InsBrokRules.dueReminderStage(5, null)).isEqualTo(7);
        assertThat(InsBrokRules.dueReminderStage(12, null)).isEqualTo(14);
        assertThat(InsBrokRules.dueReminderStage(15, null)).isEqualTo(30);
    }

    @Test
    void aPremiumMustBeEnteredAndAboveZero() {
        assertThat(InsBrokRules.hasPremium(null)).isFalse();
        assertThat(InsBrokRules.hasPremium(java.math.BigDecimal.ZERO)).isFalse();
        assertThat(InsBrokRules.hasPremium(new java.math.BigDecimal("-1"))).isFalse();
        assertThat(InsBrokRules.hasPremium(new java.math.BigDecimal("0.01"))).isTrue();
    }

    @Test
    void aPersonNeedsANameAndAKnownRole() {
        assertThat(InsBrokRules.contactProblem("Thandi M", "DIRECTOR", null, null, null, null)).isNull();
        assertThat(InsBrokRules.contactProblem(" ", "DIRECTOR", null, null, null, null)).isNotNull();
        assertThat(InsBrokRules.contactProblem(null, "DIRECTOR", null, null, null, null)).isNotNull();
        assertThat(InsBrokRules.contactProblem("A", "BOSS", null, null, null, null)).isNotNull();
        assertThat(InsBrokRules.contactProblem("A", null, null, null, null, null)).isNotNull();
        assertThat(InsBrokRules.contactProblem("x".repeat(201), "DIRECTOR", null, null, null, null)).isNotNull();
    }

    @Test
    void emailPhoneAndChannelAreCheckedOnlyWhenGiven() {
        assertThat(InsBrokRules.contactProblem("A", "SPOUSE", "a@b.co.za", "+27 82 123 4567", "WHATSAPP", null)).isNull();
        assertThat(InsBrokRules.contactProblem("A", "SPOUSE", "", "", "", null)).isNull();
        assertThat(InsBrokRules.contactProblem("A", "SPOUSE", "no-at-sign", null, null, null)).isNotNull();
        assertThat(InsBrokRules.contactProblem("A", "SPOUSE", "a b@c.com", null, null, null)).isNotNull();
        assertThat(InsBrokRules.contactProblem("A", "SPOUSE", "a@b", null, null, null)).isNotNull();
        assertThat(InsBrokRules.contactProblem("A", "SPOUSE", "a@@b.com", null, null, null)).isNotNull();
        assertThat(InsBrokRules.contactProblem("A", "SPOUSE", null, "call me", null, null)).isNotNull();
        assertThat(InsBrokRules.contactProblem("A", "SPOUSE", null, null, "PIGEON", null)).isNotNull();
        assertThat(InsBrokRules.contactProblem("A", "SPOUSE", null, null, null, "n".repeat(1001))).isNotNull();
    }

    @Test
    void aGroupNeedsANameATypeAndTheStartingClientsRole() {
        InsBrokRules.requireGroup("The Mokoena family", "FAMILY", "PRINCIPAL");
        for (String[] bad : new String[][]{{"", "FAMILY", "PRINCIPAL"}, {null, "FAMILY", "PRINCIPAL"}, {"G", "CLUB", "PRINCIPAL"}, {"G", "FAMILY", "BOSS"}, {"G", null, "MEMBER"}}) {
            boolean refused = false;
            try { InsBrokRules.requireGroup(bad[0], bad[1], bad[2]); } catch (IllegalArgumentException e) { refused = true; }
            assertThat(refused).isTrue();
        }
    }

    @Test
    void itemChangesFollowRequestedReceivedVerifiedOrWaived() {
        assertThat(InsBrokRules.itemChangeProblem("REQUESTED", "RECEIVED", "Drive: /clients/42/id.pdf", null)).isNull();
        assertThat(InsBrokRules.itemChangeProblem("RECEIVED", "VERIFIED", null, null)).isNull();
        assertThat(InsBrokRules.itemChangeProblem("REQUESTED", "WAIVED", null, "Not applicable to a minor")).isNull();
        assertThat(InsBrokRules.itemChangeProblem("RECEIVED", "REQUESTED", null, null)).isNull();
        assertThat(InsBrokRules.itemChangeProblem("REQUESTED", "RECEIVED", " ", null)).isNotNull();       // needs evidence reference
        assertThat(InsBrokRules.itemChangeProblem("REQUESTED", "VERIFIED", null, null)).isNotNull();      // cannot skip received
        assertThat(InsBrokRules.itemChangeProblem("WAIVED", "VERIFIED", null, null)).isNotNull();
        assertThat(InsBrokRules.itemChangeProblem("REQUESTED", "WAIVED", null, "ab")).isNotNull();        // reason too short
        assertThat(InsBrokRules.itemChangeProblem("REQUESTED", "REQUESTED", null, null)).isNotNull();     // no change
        assertThat(InsBrokRules.itemChangeProblem("REQUESTED", "DONE", null, null)).isNotNull();
        assertThat(InsBrokRules.itemChangeProblem("REQUESTED", "RECEIVED", "x".repeat(201), null)).isNotNull();
    }

    @Test
    void onlyAdminsVerifyOrTakeAVerificationBack() {
        assertThat(InsBrokRules.itemChangeNeedsAdmin("RECEIVED", "VERIFIED")).isTrue();
        assertThat(InsBrokRules.itemChangeNeedsAdmin("VERIFIED", "REQUESTED")).isTrue();
        assertThat(InsBrokRules.itemChangeNeedsAdmin("REQUESTED", "RECEIVED")).isFalse();
        assertThat(InsBrokRules.itemChangeNeedsAdmin("REQUESTED", "WAIVED")).isFalse();
    }

    @Test
    void approvalNeedsEveryRequiredItemVerifiedOrWaived() {
        java.util.List<InsBrokRules.ItemRow> items = java.util.List.of(new InsBrokRules.ItemRow(true, "VERIFIED"), new InsBrokRules.ItemRow(true, "WAIVED"),
                new InsBrokRules.ItemRow(false, "REQUESTED"), new InsBrokRules.ItemRow(true, "RECEIVED"), new InsBrokRules.ItemRow(true, "REQUESTED"));
        assertThat(InsBrokRules.missingRequired(items)).isEqualTo(2);
        assertThat(InsBrokRules.missingRequired(java.util.List.of())).isEqualTo(0);
        assertThat(InsBrokRules.decisionProblem("APPROVED", null, 0)).isNull();
        assertThat(InsBrokRules.decisionProblem("APPROVED", null, 1)).isEqualTo("1 required item is not yet verified or waived");
        assertThat(InsBrokRules.decisionProblem("APPROVED", null, 3)).isEqualTo("3 required items are not yet verified or waived");
    }

    @Test
    void otherDecisionsNeedAReasonAndAKnownName() {
        assertThat(InsBrokRules.decisionProblem("REJECTED", "Could not verify identity", 5)).isNull();
        assertThat(InsBrokRules.decisionProblem("ON_HOLD", null, 0)).isNotNull();
        assertThat(InsBrokRules.decisionProblem("REOPENED", "ab", 0)).isNotNull();
        assertThat(InsBrokRules.decisionProblem("DONE", "reason here", 0)).isNotNull();
        assertThat(InsBrokRules.decisionProblem(null, "reason here", 0)).isNotNull();
    }

    @Test
    void onboardingStatusIsTheLatestDecision() {
        assertThat(InsBrokRules.onboardingStatus(false, "APPROVED")).isEqualTo("NOT_STARTED");
        assertThat(InsBrokRules.onboardingStatus(true, null)).isEqualTo("IN_PROGRESS");
        assertThat(InsBrokRules.onboardingStatus(true, "REOPENED")).isEqualTo("IN_PROGRESS");
        assertThat(InsBrokRules.onboardingStatus(true, "APPROVED")).isEqualTo("APPROVED");
        assertThat(InsBrokRules.onboardingStatus(true, "ON_HOLD")).isEqualTo("ON_HOLD");
    }

    @Test
    void aTemplateNeedsAKnownClientTypeAndAName() {
        InsBrokRules.requireTemplate("COMMERCIAL", "Proof of address");
        for (String[] bad : new String[][]{{"TRUST", "x"}, {null, "x"}, {"INDIVIDUAL", " "}, {"INDIVIDUAL", null}, {"INDIVIDUAL", "n".repeat(121)}}) {
            boolean refused = false;
            try { InsBrokRules.requireTemplate(bad[0], bad[1]); } catch (IllegalArgumentException e) { refused = true; }
            assertThat(refused).isTrue();
        }
    }

    @Test
    void labelsNeedAKindAndAName() {
        InsBrokRules.requireLabel("STAGE", "Prospect");
        InsBrokRules.requireLabel("SEGMENT", "Fleet");
        for (String[] bad : new String[][]{{"OTHER", "x"}, {null, "x"}, {"STAGE", " "}, {"STAGE", null}, {"STAGE", "n".repeat(61)}}) {
            try { InsBrokRules.requireLabel(bad[0], bad[1]); throw new AssertionError("accepted " + bad[0] + "/" + bad[1]); }
            catch (IllegalArgumentException expected) { /* refused */ }
        }
        InsBrokRules.requireLabel("STAGE", "n".repeat(60));
    }

    @Test
    void anIdentityNumberShapeIsSpottedWhateverTheSpacing() {
        assertThat(InsBrokRules.looksLikeIdNumber("id 8001015009087 given")).isTrue();
        assertThat(InsBrokRules.looksLikeIdNumber("800101 5009 087")).isTrue();
        assertThat(InsBrokRules.looksLikeIdNumber("800101-5009-087")).isTrue();
        assertThat(InsBrokRules.looksLikeIdNumber("policy 123456789012 renewed")).isFalse();
        assertThat(InsBrokRules.looksLikeIdNumber("1234567 then words 123456")).isFalse();
        assertThat(InsBrokRules.looksLikeIdNumber(null)).isFalse();
    }

    @Test
    void aContactNoteIsCheckedBeforeItIsKept() {
        java.time.LocalDate today = java.time.LocalDate.of(2026, 12, 19);
        java.time.LocalDate d = today.minusDays(1);
        assertThat(InsBrokRules.commProblem(d, "CALL", "Asked about the renewal", null, today)).isNull();
        assertThat(InsBrokRules.commProblem(today, "EMAIL", "Sent the quote", today, today)).isNull();
        assertThat(InsBrokRules.commProblem(null, "CALL", "Asked about it", null, today)).isEqualTo("Enter the date of the contact");
        assertThat(InsBrokRules.commProblem(today.plusDays(1), "CALL", "Asked about it", null, today)).isEqualTo("The date of the contact cannot be in the future");
        assertThat(InsBrokRules.commProblem(d, "FAX", "Asked about it", null, today)).isEqualTo("Choose how you were in touch");
        assertThat(InsBrokRules.commProblem(d, null, "Asked about it", null, today)).isEqualTo("Choose how you were in touch");
        assertThat(InsBrokRules.commProblem(d, "CALL", "ok", null, today)).isEqualTo("Write a short note about what was discussed");
        assertThat(InsBrokRules.commProblem(d, "CALL", "x".repeat(1001), null, today)).isEqualTo("The note is too long");
        assertThat(InsBrokRules.commProblem(d, "CALL", "x".repeat(1000), null, today)).isNull();
        assertThat(InsBrokRules.commProblem(d, "CALL", "ID is 8001015009087", null, today)).isEqualTo("Do not put identity numbers in a note");
        assertThat(InsBrokRules.commProblem(d, "CALL", "Asked about it", d.minusDays(1), today)).isEqualTo("The follow-up date cannot be before the contact");
        InsBrokRules.requireComm(d, "CALL", "Asked about it", null, today);
        try { InsBrokRules.requireComm(d, "CALL", "no", null, today); throw new AssertionError("accepted"); }
        catch (IllegalArgumentException expected) { /* refused */ }
    }

    @Test
    void theRenewalLookaheadStaysWithinItsLimits() {
        InsBrokRules.requireLookahead(14);
        InsBrokRules.requireLookahead(90);
        InsBrokRules.requireLookahead(365);
        for (Integer bad : new Integer[]{null, 13, 366, 0, -5}) {
            try { InsBrokRules.requireLookahead(bad); throw new AssertionError("accepted " + bad); }
            catch (IllegalArgumentException expected) { /* refused */ }
        }
        assertThat(InsBrokRules.RENEWAL_LOOKAHEAD_DEFAULT).isEqualTo(90);
    }

    @Test
    void aRenewalOutcomeNeedsAReasonUnlessRenewed() {
        assertThat(InsBrokRules.renewalOutcomeProblem("RENEWED", null)).isNull();
        assertThat(InsBrokRules.renewalOutcomeProblem("RENEWED", "")).isNull();
        assertThat(InsBrokRules.renewalOutcomeProblem("MOVED", "Better price elsewhere")).isNull();
        assertThat(InsBrokRules.renewalOutcomeProblem("DECLINED", "no")).isEqualTo("Say why in a few words");
        assertThat(InsBrokRules.renewalOutcomeProblem("LAPSED", null)).isEqualTo("Say why in a few words");
        assertThat(InsBrokRules.renewalOutcomeProblem("MOVED", "   ")).isEqualTo("Say why in a few words");
        assertThat(InsBrokRules.renewalOutcomeProblem("OTHER", "x")).isEqualTo("Choose what happened at renewal");
        assertThat(InsBrokRules.renewalOutcomeProblem(null, "x")).isEqualTo("Choose what happened at renewal");
        assertThat(InsBrokRules.renewalOutcomeProblem("DECLINED", "x".repeat(501))).isEqualTo("The note is too long");
        assertThat(InsBrokRules.renewalOutcomeProblem("DECLINED", "x".repeat(500))).isNull();
        assertThat(InsBrokRules.renewalOutcomeProblem("RENEWED", "id 8001015009087")).isEqualTo("Do not put identity numbers in a note");
        InsBrokRules.requireRenewalOutcome("RENEWED", null);
        try { InsBrokRules.requireRenewalOutcome("LAPSED", ""); throw new AssertionError("accepted"); }
        catch (IllegalArgumentException expected) { /* refused */ }
    }

    @Test
    void aRenewalIsOverdueUrgentSoonOrUpcomingUntilAnOutcomeIsRecorded() {
        assertThat(InsBrokRules.renewalState(-1, false)).isEqualTo("OVERDUE");
        assertThat(InsBrokRules.renewalState(0, false)).isEqualTo("URGENT");
        assertThat(InsBrokRules.renewalState(7, false)).isEqualTo("URGENT");
        assertThat(InsBrokRules.renewalState(8, false)).isEqualTo("DUE_SOON");
        assertThat(InsBrokRules.renewalState(30, false)).isEqualTo("DUE_SOON");
        assertThat(InsBrokRules.renewalState(31, false)).isEqualTo("UPCOMING");
        assertThat(InsBrokRules.renewalState(-20, true)).isEqualTo("DONE");
        assertThat(InsBrokRules.renewalState(60, true)).isEqualTo("DONE");
    }

    @Test
    void aLeadNeedsANameATypeAndSaneDetails() {
        java.math.BigDecimal ten = new java.math.BigDecimal("10");
        assertThat(InsBrokRules.leadProblem("Acme", "COMMERCIAL", "a@b.co", "+27 82 123-4567", "Referral", "Fleet cover", "Met at expo", ten)).isNull();
        assertThat(InsBrokRules.leadProblem("Acme", "INDIVIDUAL", null, null, null, null, null, null)).isNull();
        assertThat(InsBrokRules.leadProblem(" ", "INDIVIDUAL", null, null, null, null, null, null)).isEqualTo("Enter the name of the person or business");
        assertThat(InsBrokRules.leadProblem("x".repeat(201), "INDIVIDUAL", null, null, null, null, null, null)).isEqualTo("The name is too long");
        assertThat(InsBrokRules.leadProblem("Acme", "OTHER", null, null, null, null, null, null)).isEqualTo("Choose whether this is an individual or a business");
        assertThat(InsBrokRules.leadProblem("Acme", null, null, null, null, null, null, null)).isEqualTo("Choose whether this is an individual or a business");
        assertThat(InsBrokRules.leadProblem("Acme", "INDIVIDUAL", "not an email", null, null, null, null, null)).isEqualTo("Enter a valid email address");
        assertThat(InsBrokRules.leadProblem("Acme", "INDIVIDUAL", null, "abc", null, null, null, null)).isEqualTo("Enter a valid phone number");
        assertThat(InsBrokRules.leadProblem("Acme", "INDIVIDUAL", null, "1".repeat(31), null, null, null, null)).isEqualTo("Enter a valid phone number");
        assertThat(InsBrokRules.leadProblem("Acme", "INDIVIDUAL", null, null, "s".repeat(41), null, null, null)).isEqualTo("The source is too long");
        assertThat(InsBrokRules.leadProblem("Acme", "INDIVIDUAL", null, null, null, "i".repeat(201), null, null)).isEqualTo("What they are interested in is too long");
        assertThat(InsBrokRules.leadProblem("Acme", "INDIVIDUAL", null, null, null, null, "n".repeat(1001), null)).isEqualTo("The notes are too long");
        assertThat(InsBrokRules.leadProblem("Acme", "INDIVIDUAL", null, null, null, null, "id 8001015009087", null)).isEqualTo("Do not put identity numbers on a lead");
        assertThat(InsBrokRules.leadProblem("8001015009087", "INDIVIDUAL", null, null, null, null, null, null)).isEqualTo("Do not put identity numbers on a lead");
        assertThat(InsBrokRules.leadProblem("Acme", "INDIVIDUAL", null, null, null, "8001015009087", null, null)).isEqualTo("Do not put identity numbers on a lead");
        assertThat(InsBrokRules.leadProblem("Acme", "INDIVIDUAL", null, null, null, null, null, new java.math.BigDecimal("-1"))).isEqualTo("Enter a premium of zero or more");
        assertThat(InsBrokRules.leadProblem("Acme", "INDIVIDUAL", null, null, null, null, null, java.math.BigDecimal.ZERO)).isNull();
        try { InsBrokRules.requireLead(" ", "INDIVIDUAL", null, null, null, null, null, null); throw new AssertionError("accepted"); }
        catch (IllegalArgumentException expected) { /* refused */ }
    }

    @Test
    void aLostLeadNeedsAReasonAndOnlyAnOpenLeadCanChange() {
        InsBrokRules.requireLostReason("Went with a competitor");
        for (String bad : new String[]{null, "", "no", "x".repeat(501), "id 8001015009087"}) {
            try { InsBrokRules.requireLostReason(bad); throw new AssertionError("accepted " + bad); }
            catch (IllegalArgumentException expected) { /* refused */ }
        }
        InsBrokRules.requireLostReason("x".repeat(500));
        InsBrokRules.requireOpenLead("OPEN");
        for (String closed : new String[]{"WON", "LOST"}) {
            try { InsBrokRules.requireOpenLead(closed); throw new AssertionError("accepted " + closed); }
            catch (IllegalStateException expected) { /* refused */ }
        }
        assertThat(InsBrokRules.LABEL_KINDS.contains("LEAD_STAGE")).isTrue();
    }

    @Test
    void anEndorsementNeedsATypeADateAndADescription() {
        java.time.LocalDate d = java.time.LocalDate.of(2026, 12, 19);
        assertThat(InsBrokRules.endorsementProblem("ADD_ASSET", d, "Add the second vehicle", new java.math.BigDecimal("-120.50"))).isNull();
        assertThat(InsBrokRules.endorsementProblem("OTHER", d, "abc", null)).isNull();
        assertThat(InsBrokRules.endorsementProblem("SWAP", d, "Add vehicle", null)).isEqualTo("Choose what kind of change this is");
        assertThat(InsBrokRules.endorsementProblem(null, d, "Add vehicle", null)).isEqualTo("Choose what kind of change this is");
        assertThat(InsBrokRules.endorsementProblem("OTHER", null, "Add vehicle", null)).isEqualTo("Enter the date the change takes effect");
        assertThat(InsBrokRules.endorsementProblem("OTHER", d, "ab", null)).isEqualTo("Describe the change in a few words");
        assertThat(InsBrokRules.endorsementProblem("OTHER", d, null, null)).isEqualTo("Describe the change in a few words");
        assertThat(InsBrokRules.endorsementProblem("OTHER", d, "x".repeat(1001), null)).isEqualTo("The description is too long");
        assertThat(InsBrokRules.endorsementProblem("OTHER", d, "x".repeat(1000), null)).isNull();
        assertThat(InsBrokRules.endorsementProblem("OTHER", d, "id 8001015009087", null)).isEqualTo("Do not put identity numbers in a description");
        assertThat(InsBrokRules.endorsementProblem("OTHER", d, "Add vehicle", new java.math.BigDecimal("-2000000000"))).isEqualTo("The premium change is too large");
        assertThat(InsBrokRules.endorsementProblem("OTHER", d, "Add vehicle", new java.math.BigDecimal("1000000000"))).isNull();
        try { InsBrokRules.requireEndorsement("OTHER", d, "no", null); throw new AssertionError("accepted"); }
        catch (IllegalArgumentException expected) { /* refused */ }
    }

    @Test
    void anEndorsementMovesInOrderAndNeverBackwards() {
        assertThat(InsBrokRules.endorsementMoveAllowed("REQUESTED", "SUBMITTED")).isTrue();
        assertThat(InsBrokRules.endorsementMoveAllowed("REQUESTED", "DECLINED")).isTrue();
        assertThat(InsBrokRules.endorsementMoveAllowed("SUBMITTED", "CONFIRMED")).isTrue();
        assertThat(InsBrokRules.endorsementMoveAllowed("SUBMITTED", "DECLINED")).isTrue();
        assertThat(InsBrokRules.endorsementMoveAllowed("REQUESTED", "CONFIRMED")).isFalse();
        assertThat(InsBrokRules.endorsementMoveAllowed("SUBMITTED", "REQUESTED")).isFalse();
        assertThat(InsBrokRules.endorsementMoveAllowed("SUBMITTED", "SUBMITTED")).isFalse();
        for (String done : new String[]{"CONFIRMED", "DECLINED"}) {
            for (String to : new String[]{"REQUESTED", "SUBMITTED", "CONFIRMED", "DECLINED"}) assertThat(InsBrokRules.endorsementMoveAllowed(done, to)).isFalse();
        }
    }

    @Test
    void confirmingNeedsTheInsurersReferenceAndDecliningNeedsAReason() {
        InsBrokRules.requireEndorsementMove("REQUESTED", "SUBMITTED", null, null);
        InsBrokRules.requireEndorsementMove("SUBMITTED", "CONFIRMED", "END-12345", null);
        InsBrokRules.requireEndorsementMove("SUBMITTED", "DECLINED", null, "Insurer refused the cover");
        String[][] bad = {{"SUBMITTED", "CONFIRMED", null, null}, {"SUBMITTED", "CONFIRMED", "ab", null}, {"SUBMITTED", "CONFIRMED", "r".repeat(61), null},
                {"SUBMITTED", "DECLINED", null, null}, {"SUBMITTED", "DECLINED", null, "no"}, {"SUBMITTED", "DECLINED", null, "x".repeat(501)},
                {"REQUESTED", "DECLINED", null, "id 8001015009087"}};
        for (String[] b : bad) {
            try { InsBrokRules.requireEndorsementMove(b[0], b[1], b[2], b[3]); throw new AssertionError("accepted " + String.join("/", String.valueOf(b[1]), String.valueOf(b[2]), String.valueOf(b[3]))); }
            catch (IllegalArgumentException expected) { /* refused */ }
        }
        InsBrokRules.requireEndorsementMove("SUBMITTED", "CONFIRMED", "r".repeat(60), null);
        try { InsBrokRules.requireEndorsementMove("CONFIRMED", "DECLINED", null, "Changed my mind"); throw new AssertionError("accepted"); }
        catch (IllegalStateException expected) { /* refused */ }
    }

    @Test
    void aClaimNeedsADatePastOrTodayADescriptionAndASaneAmount() {
        java.time.LocalDate today = java.time.LocalDate.of(2026, 12, 19);
        assertThat(InsBrokRules.claimProblem(today, "Rear-ended at a robot", null, today)).isNull();
        assertThat(InsBrokRules.claimProblem(today.minusDays(3), "abc", java.math.BigDecimal.ZERO, today)).isNull();
        assertThat(InsBrokRules.claimProblem(null, "Rear-ended", null, today)).isEqualTo("Enter the date it happened");
        assertThat(InsBrokRules.claimProblem(today.plusDays(1), "Rear-ended", null, today)).isEqualTo("The date it happened cannot be in the future");
        assertThat(InsBrokRules.claimProblem(today, "ab", null, today)).isEqualTo("Describe what happened in a few words");
        assertThat(InsBrokRules.claimProblem(today, null, null, today)).isEqualTo("Describe what happened in a few words");
        assertThat(InsBrokRules.claimProblem(today, "x".repeat(1001), null, today)).isEqualTo("The description is too long");
        assertThat(InsBrokRules.claimProblem(today, "x".repeat(1000), null, today)).isNull();
        assertThat(InsBrokRules.claimProblem(today, "id 8001015009087", null, today)).isEqualTo("Do not put identity numbers in a description");
        assertThat(InsBrokRules.claimProblem(today, "Rear-ended", new java.math.BigDecimal("-1"), today)).isEqualTo("Enter an amount of zero or more");
        assertThat(InsBrokRules.claimProblem(today, "Rear-ended", new java.math.BigDecimal("10000000001"), today)).isEqualTo("Enter an amount of zero or more");
        assertThat(InsBrokRules.claimProblem(today, "Rear-ended", new java.math.BigDecimal("10000000000"), today)).isNull();
        try { InsBrokRules.requireClaim(today, "no", null, today); throw new AssertionError("accepted"); }
        catch (IllegalArgumentException expected) { /* refused */ }
    }

    @Test
    void aClaimMovesForwardOnlyAndAClosedClaimIsFinal() {
        String[][] allowed = {{"REPORTED", "SENT"}, {"REPORTED", "CLOSED"}, {"SENT", "ASSESSMENT"}, {"SENT", "SETTLED"}, {"SENT", "REJECTED"}, {"SENT", "CLOSED"},
                {"ASSESSMENT", "SETTLED"}, {"ASSESSMENT", "REJECTED"}, {"ASSESSMENT", "CLOSED"}, {"SETTLED", "CLOSED"}, {"REJECTED", "CLOSED"}};
        for (String[] a : allowed) assertThat(InsBrokRules.claimMoveAllowed(a[0], a[1])).as(a[0] + ">" + a[1]).isTrue();
        String[][] refused = {{"REPORTED", "ASSESSMENT"}, {"REPORTED", "SETTLED"}, {"REPORTED", "REJECTED"}, {"SENT", "REPORTED"}, {"SENT", "SENT"}, {"ASSESSMENT", "SENT"},
                {"SETTLED", "REJECTED"}, {"SETTLED", "SETTLED"}, {"REJECTED", "SETTLED"}, {"CLOSED", "REPORTED"}, {"CLOSED", "CLOSED"}, {"CLOSED", "SENT"}};
        for (String[] r : refused) assertThat(InsBrokRules.claimMoveAllowed(r[0], r[1])).as(r[0] + ">" + r[1]).isFalse();
        assertThat(InsBrokRules.claimMoveAllowed(null, "SENT")).isFalse();
        assertThat(InsBrokRules.claimMoveAllowed("SENT", null)).isFalse();
    }

    @Test
    void settlingNeedsAnAmountAndRejectingOrWithdrawingNeedsANote() {
        java.math.BigDecimal amt = new java.math.BigDecimal("4500.00");
        InsBrokRules.requireClaimMove("REPORTED", "SENT", null, null, null);
        InsBrokRules.requireClaimMove("SENT", "ASSESSMENT", "CLM-1", null, null);
        InsBrokRules.requireClaimMove("ASSESSMENT", "SETTLED", null, amt, null);
        InsBrokRules.requireClaimMove("ASSESSMENT", "SETTLED", null, java.math.BigDecimal.ZERO, null);
        InsBrokRules.requireClaimMove("ASSESSMENT", "REJECTED", null, null, "Outside the cover");
        InsBrokRules.requireClaimMove("SETTLED", "CLOSED", null, null, null);
        InsBrokRules.requireClaimMove("REJECTED", "CLOSED", null, null, null);
        InsBrokRules.requireClaimMove("REPORTED", "CLOSED", null, null, "Client withdrew it");
        Object[][] bad = {{"ASSESSMENT", "SETTLED", null, null, null}, {"ASSESSMENT", "SETTLED", null, new java.math.BigDecimal("-1"), null},
                {"ASSESSMENT", "SETTLED", null, new java.math.BigDecimal("10000000001"), null}, {"ASSESSMENT", "REJECTED", null, null, null},
                {"ASSESSMENT", "REJECTED", null, null, "no"}, {"REPORTED", "CLOSED", null, null, null}, {"SENT", "CLOSED", null, null, "no"},
                {"SENT", "ASSESSMENT", "r".repeat(61), null, null}, {"SENT", "REJECTED", null, null, "x".repeat(501)}, {"SENT", "REJECTED", null, null, "id 8001015009087"}};
        for (Object[] b : bad) {
            try { InsBrokRules.requireClaimMove((String) b[0], (String) b[1], (String) b[2], (java.math.BigDecimal) b[3], (String) b[4]); throw new AssertionError("accepted " + b[0] + ">" + b[1] + " " + b[4]); }
            catch (IllegalArgumentException expected) { /* refused */ }
        }
        InsBrokRules.requireClaimMove("SENT", "ASSESSMENT", "r".repeat(60), null, null);
        try { InsBrokRules.requireClaimMove("CLOSED", "SENT", null, null, null); throw new AssertionError("accepted"); }
        catch (IllegalStateException expected) { /* refused */ }
    }

    @Test
    void aComplaintNeedsADateNotInTheFutureAndASubject() {
        java.time.LocalDate today = java.time.LocalDate.of(2026, 12, 19);
        assertThat(InsBrokRules.complaintProblem(today, "Slow claim handling", null, today)).isNull();
        assertThat(InsBrokRules.complaintProblem(today.minusDays(2), "abc", "details", today)).isNull();
        assertThat(InsBrokRules.complaintProblem(null, "Slow claim handling", null, today)).isEqualTo("Enter the date the complaint was received");
        assertThat(InsBrokRules.complaintProblem(today.plusDays(1), "Slow claim handling", null, today)).isEqualTo("The date received cannot be in the future");
        assertThat(InsBrokRules.complaintProblem(today, "ab", null, today)).isEqualTo("Say what the complaint is about in a few words");
        assertThat(InsBrokRules.complaintProblem(today, null, null, today)).isEqualTo("Say what the complaint is about in a few words");
        assertThat(InsBrokRules.complaintProblem(today, "s".repeat(201), null, today)).isEqualTo("The subject is too long");
        assertThat(InsBrokRules.complaintProblem(today, "s".repeat(200), null, today)).isNull();
        assertThat(InsBrokRules.complaintProblem(today, "Slow", "d".repeat(1001), today)).isEqualTo("The details are too long");
        assertThat(InsBrokRules.complaintProblem(today, "Slow", "d".repeat(1000), today)).isNull();
        assertThat(InsBrokRules.complaintProblem(today, "id 8001015009087", null, today)).isEqualTo("Do not put identity numbers in a complaint");
        assertThat(InsBrokRules.complaintProblem(today, "Slow claim", "my id 8001015009087", today)).isEqualTo("Do not put identity numbers in a complaint");
        try { InsBrokRules.requireComplaint(today, "no", null, today); throw new AssertionError("accepted"); }
        catch (IllegalArgumentException expected) { /* refused */ }
    }

    @Test
    void aComplaintMovesForwardOneStepAtATime() {
        assertThat(InsBrokRules.complaintMoveAllowed("RECEIVED", "INVESTIGATING")).isTrue();
        assertThat(InsBrokRules.complaintMoveAllowed("INVESTIGATING", "RESOLVED")).isTrue();
        assertThat(InsBrokRules.complaintMoveAllowed("RESOLVED", "CLOSED")).isTrue();
        String[][] refused = {{"RECEIVED", "RESOLVED"}, {"RECEIVED", "CLOSED"}, {"RECEIVED", "RECEIVED"}, {"INVESTIGATING", "RECEIVED"}, {"INVESTIGATING", "CLOSED"},
                {"INVESTIGATING", "INVESTIGATING"}, {"RESOLVED", "INVESTIGATING"}, {"RESOLVED", "RESOLVED"}, {"CLOSED", "RECEIVED"}, {"CLOSED", "CLOSED"}};
        for (String[] r : refused) assertThat(InsBrokRules.complaintMoveAllowed(r[0], r[1])).as(r[0] + ">" + r[1]).isFalse();
        assertThat(InsBrokRules.complaintMoveAllowed(null, "CLOSED")).isFalse();
        assertThat(InsBrokRules.complaintMoveAllowed("RESOLVED", null)).isFalse();
    }

    @Test
    void resolvingNeedsAnOutcomeNoteAndTheOthersDoNot() {
        InsBrokRules.requireComplaintMove("RECEIVED", "INVESTIGATING", null);
        InsBrokRules.requireComplaintMove("INVESTIGATING", "RESOLVED", "Apologised and paid the excess");
        InsBrokRules.requireComplaintMove("RESOLVED", "CLOSED", null);
        for (String bad : new String[]{null, "", "  ", "no"}) {
            try { InsBrokRules.requireComplaintMove("INVESTIGATING", "RESOLVED", bad); throw new AssertionError("accepted " + bad); }
            catch (IllegalArgumentException expected) { /* refused */ }
        }
        for (String bad : new String[]{"x".repeat(501), "id 8001015009087"}) {
            try { InsBrokRules.requireComplaintMove("INVESTIGATING", "RESOLVED", bad); throw new AssertionError("accepted"); }
            catch (IllegalArgumentException expected) { /* refused */ }
        }
        InsBrokRules.requireComplaintMove("INVESTIGATING", "RESOLVED", "x".repeat(500));
        try { InsBrokRules.requireComplaintMove("CLOSED", "RESOLVED", "Fine"); throw new AssertionError("accepted"); }
        catch (IllegalStateException expected) { /* refused */ }
    }

    @Test
    void daysOpenRunToTodayWhileOpenAndToTheCloseDateOnceClosed() {
        java.time.LocalDate r = java.time.LocalDate.of(2026, 12, 1), today = java.time.LocalDate.of(2026, 12, 19);
        assertThat(InsBrokRules.complaintDaysOpen(r, null, today)).isEqualTo(18L);
        assertThat(InsBrokRules.complaintDaysOpen(r, java.time.LocalDate.of(2026, 12, 8), today)).isEqualTo(7L);
        assertThat(InsBrokRules.complaintDaysOpen(r, r, today)).isEqualTo(0L);
        assertThat(InsBrokRules.complaintDaysOpen(today, null, today)).isEqualTo(0L);
        assertThat(InsBrokRules.complaintDaysOpen(today.plusDays(3), null, today)).isEqualTo(0L);
    }

    @Test
    void aFeeNeedsAPositiveAmountAndADateNotInTheFuture() {
        java.time.LocalDate today = java.time.LocalDate.of(2026, 12, 19);
        java.math.BigDecimal a = new java.math.BigDecimal("250");
        assertThat(InsBrokRules.feeProblem(a, today, null, null, today)).isNull();
        assertThat(InsBrokRules.feeProblem(new java.math.BigDecimal("0.01"), today.minusDays(3), "R1", "note", today)).isNull();
        assertThat(InsBrokRules.feeProblem(null, today, null, null, today)).isEqualTo("Enter the fee amount");
        assertThat(InsBrokRules.feeProblem(java.math.BigDecimal.ZERO, today, null, null, today)).isEqualTo("Enter the fee amount");
        assertThat(InsBrokRules.feeProblem(new java.math.BigDecimal("-1"), today, null, null, today)).isEqualTo("Enter the fee amount");
        assertThat(InsBrokRules.feeProblem(InsBrokRules.FEE_AMOUNT_MAX, today, null, null, today)).isNull();
        assertThat(InsBrokRules.feeProblem(InsBrokRules.FEE_AMOUNT_MAX.add(java.math.BigDecimal.ONE), today, null, null, today)).isEqualTo("The fee amount is too large");
        assertThat(InsBrokRules.feeProblem(a, null, null, null, today)).isEqualTo("Enter the date the fee was charged");
        assertThat(InsBrokRules.feeProblem(a, today.plusDays(1), null, null, today)).isEqualTo("The date charged cannot be in the future");
    }

    @Test
    void aFeeReferenceAndNoteAreLimitedAndRefuseIdentityNumbers() {
        java.time.LocalDate today = java.time.LocalDate.of(2026, 12, 19);
        java.math.BigDecimal a = new java.math.BigDecimal("10");
        assertThat(InsBrokRules.feeProblem(a, today, "r".repeat(60), null, today)).isNull();
        assertThat(InsBrokRules.feeProblem(a, today, "r".repeat(61), null, today)).isEqualTo("The reference is too long");
        assertThat(InsBrokRules.feeProblem(a, today, null, "n".repeat(500), today)).isNull();
        assertThat(InsBrokRules.feeProblem(a, today, null, "n".repeat(501), today)).isEqualTo("The note is too long");
        assertThat(InsBrokRules.feeProblem(a, today, null, "8001015009087", today)).isEqualTo("Do not put identity numbers on a fee");
        assertThat(InsBrokRules.feeProblem(a, today, "800101 5009 087", null, today)).isEqualTo("Do not put identity numbers on a fee");
        try { InsBrokRules.requireFee(null, today, null, null, today); throw new AssertionError("accepted"); }
        catch (IllegalArgumentException expected) { /* refused */ }
    }

    @Test
    void aChargedFeeIsPaidOrWaivedOnceAndThenFinal() {
        assertThat(InsBrokRules.feeMoveAllowed("CHARGED", "PAID")).isTrue();
        assertThat(InsBrokRules.feeMoveAllowed("CHARGED", "WAIVED")).isTrue();
        assertThat(InsBrokRules.feeMoveAllowed("CHARGED", "CHARGED")).isFalse();
        assertThat(InsBrokRules.feeMoveAllowed("PAID", "WAIVED")).isFalse();
        assertThat(InsBrokRules.feeMoveAllowed("PAID", "CHARGED")).isFalse();
        assertThat(InsBrokRules.feeMoveAllowed("WAIVED", "PAID")).isFalse();
        assertThat(InsBrokRules.feeMoveAllowed(null, "PAID")).isFalse();
        java.time.LocalDate today = java.time.LocalDate.of(2026, 12, 19), charged = today.minusDays(5);
        try { InsBrokRules.requireFeeMove("PAID", "WAIVED", charged, null, "Goodwill", today); throw new AssertionError("accepted"); }
        catch (IllegalStateException expected) { /* refused */ }
    }

    @Test
    void payingNeedsASensibleDateAndWaivingNeedsAReason() {
        java.time.LocalDate today = java.time.LocalDate.of(2026, 12, 19), charged = today.minusDays(5);
        InsBrokRules.requireFeeMove("CHARGED", "PAID", charged, charged, null, today);
        InsBrokRules.requireFeeMove("CHARGED", "PAID", charged, today, null, today);
        InsBrokRules.requireFeeMove("CHARGED", "WAIVED", charged, null, "Goodwill", today);
        InsBrokRules.requireFeeMove("CHARGED", "WAIVED", charged, null, "r".repeat(500), today);
        Object[][] bad = {
            {"PAID", null, null}, {"PAID", today.plusDays(1), null}, {"PAID", charged.minusDays(1), null},
            {"WAIVED", null, null}, {"WAIVED", null, "ab"}, {"WAIVED", null, "r".repeat(501)}, {"WAIVED", null, "8001015009087"}};
        for (Object[] b : bad) {
            try { InsBrokRules.requireFeeMove("CHARGED", (String) b[0], charged, (java.time.LocalDate) b[1], (String) b[2], today); throw new AssertionError("accepted " + b[0] + "/" + b[1] + "/" + b[2]); }
            catch (IllegalArgumentException expected) { /* refused */ }
        }
    }

    @Test
    void feeTypeIsAKindOfCompanyLabel() {
        assertThat(InsBrokRules.LABEL_KINDS.contains("FEE_TYPE")).isTrue();
        assertThat(InsBrokRules.LABEL_KINDS.contains("FEE_TYPE") && "FEE_TYPE".length() <= 10).isTrue();
        InsBrokRules.requireLabel("FEE_TYPE", "Advice fee");
    }

    @Test
    void aClientIsInScopeOnlyWhenEveryLimitThatAppliesIsMet() {
        java.util.UUID me = java.util.UUID.randomUUID(), other = java.util.UUID.randomUUID(), b1 = java.util.UUID.randomUUID(), b2 = java.util.UUID.randomUUID();
        assertThat(InsBrokRules.withinScope(null, null, other, b2)).isTrue();
        assertThat(InsBrokRules.withinScope(null, null, null, null)).isTrue();
        assertThat(InsBrokRules.withinScope(me, null, me, b2)).isTrue();
        assertThat(InsBrokRules.withinScope(me, null, other, b1)).isFalse();
        assertThat(InsBrokRules.withinScope(me, null, null, b1)).isFalse();
        assertThat(InsBrokRules.withinScope(null, b1, other, b1)).isTrue();
        assertThat(InsBrokRules.withinScope(null, b1, me, b2)).isFalse();
        assertThat(InsBrokRules.withinScope(null, b1, me, null)).isFalse();
        assertThat(InsBrokRules.withinScope(me, b1, me, b1)).isTrue();
        assertThat(InsBrokRules.withinScope(me, b1, me, b2)).isFalse();
        assertThat(InsBrokRules.withinScope(me, b1, other, b1)).isFalse();
    }

    @Test
    void aPersonWithNoBranchSeesNoClient() {
        java.util.UUID b1 = java.util.UUID.randomUUID();
        assertThat(InsBrokRules.NO_BRANCH).isEqualTo(new java.util.UUID(0L, 0L));
        assertThat(InsBrokRules.withinScope(null, InsBrokRules.NO_BRANCH, null, b1)).isFalse();
        assertThat(InsBrokRules.withinScope(null, InsBrokRules.NO_BRANCH, null, null)).isFalse();
    }

    @Test
    void branchIsAKindOfCompanyLabel() {
        assertThat(InsBrokRules.LABEL_KINDS.contains("BRANCH")).isTrue();
        InsBrokRules.requireLabel("BRANCH", "Cape Town");
    }

    private static final java.time.LocalDate T0 = java.time.LocalDate.of(2026, 12, 19);

    @Test
    void aRepresentativeNeedsANameARoleAndAStartDate() {
        java.time.LocalDate st = T0.minusYears(2);
        assertThat(InsBrokRules.representativeProblem("Thandi Dlamini", "Adviser", null, st, null)).isNull();
        assertThat(InsBrokRules.representativeProblem("Th", "Ad", "REF 1", st, st)).isNull();
        assertThat(InsBrokRules.representativeProblem(" ", "Adviser", null, st, null)).isEqualTo("Enter the person's name");
        assertThat(InsBrokRules.representativeProblem("T", "Adviser", null, st, null)).isEqualTo("Enter the person's name");
        assertThat(InsBrokRules.representativeProblem("n".repeat(121), "Adviser", null, st, null)).isEqualTo("The name is too long");
        assertThat(InsBrokRules.representativeProblem("n".repeat(120), "Adviser", null, st, null)).isNull();
        assertThat(InsBrokRules.representativeProblem("Thandi", "A", null, st, null)).isEqualTo("Enter the role");
        assertThat(InsBrokRules.representativeProblem("Thandi", "r".repeat(81), null, st, null)).isEqualTo("The role is too long");
        assertThat(InsBrokRules.representativeProblem("Thandi", "Adviser", "r".repeat(61), st, null)).isEqualTo("The reference is too long");
        assertThat(InsBrokRules.representativeProblem("Thandi", "Adviser", "r".repeat(60), st, null)).isNull();
        assertThat(InsBrokRules.representativeProblem("Thandi", "Adviser", null, null, null)).isEqualTo("Enter the start date");
        assertThat(InsBrokRules.representativeProblem("Thandi", "Adviser", null, st, st.minusDays(1))).isEqualTo("The end date cannot be before the start date");
    }

    @Test
    void aRepresentativeRefusesIdentityNumbersInAnyTypedField() {
        java.time.LocalDate st = T0.minusYears(2);
        String id = "Do not put identity numbers on a representative";
        assertThat(InsBrokRules.representativeProblem("8001015009087", "Adviser", null, st, null)).isEqualTo(id);
        assertThat(InsBrokRules.representativeProblem("Thandi", "8001015009087", null, st, null)).isEqualTo(id);
        assertThat(InsBrokRules.representativeProblem("Thandi", "Adviser", "800101 5009 087", st, null)).isEqualTo(id);
        try { InsBrokRules.requireRepresentative(" ", "Adviser", null, st, null); throw new AssertionError("accepted"); }
        catch (IllegalArgumentException expected) { /* refused */ }
    }

    @Test
    void aRepresentativeCanBeSuspendedReinstatedOrEndedAndEndedIsFinal() {
        assertThat(InsBrokRules.repMoveAllowed("ACTIVE", "SUSPENDED")).isTrue();
        assertThat(InsBrokRules.repMoveAllowed("ACTIVE", "ENDED")).isTrue();
        assertThat(InsBrokRules.repMoveAllowed("SUSPENDED", "ACTIVE")).isTrue();
        assertThat(InsBrokRules.repMoveAllowed("SUSPENDED", "ENDED")).isTrue();
        assertThat(InsBrokRules.repMoveAllowed("ACTIVE", "ACTIVE")).isFalse();
        assertThat(InsBrokRules.repMoveAllowed("SUSPENDED", "SUSPENDED")).isFalse();
        assertThat(InsBrokRules.repMoveAllowed("ENDED", "ACTIVE")).isFalse();
        assertThat(InsBrokRules.repMoveAllowed("ENDED", "SUSPENDED")).isFalse();
        assertThat(InsBrokRules.repMoveAllowed(null, "ACTIVE")).isFalse();
        try { InsBrokRules.requireRepMove("ENDED", "ACTIVE", T0.minusYears(1), null, T0); throw new AssertionError("accepted"); }
        catch (IllegalStateException expected) { /* refused */ }
    }

    @Test
    void endingNeedsAnEndDateNotBeforeTheStartAndNotInTheFuture() {
        java.time.LocalDate st = T0.minusYears(1);
        InsBrokRules.requireRepMove("ACTIVE", "ENDED", st, st, T0);
        InsBrokRules.requireRepMove("ACTIVE", "ENDED", st, T0, T0);
        InsBrokRules.requireRepMove("ACTIVE", "SUSPENDED", st, null, T0);
        InsBrokRules.requireRepMove("SUSPENDED", "ACTIVE", st, null, T0);
        java.time.LocalDate[] bad = {null, st.minusDays(1), T0.plusDays(1)};
        for (java.time.LocalDate b : bad) {
            try { InsBrokRules.requireRepMove("ACTIVE", "ENDED", st, b, T0); throw new AssertionError("accepted " + b); }
            catch (IllegalArgumentException expected) { /* refused */ }
        }
    }

    @Test
    void aTrainingEntryNeedsAnActivityADateNotInTheFutureAndPositiveHours() {
        java.math.BigDecimal h = new java.math.BigDecimal("2.5");
        assertThat(InsBrokRules.trainingProblem("Product update", null, T0, h, T0)).isNull();
        assertThat(InsBrokRules.trainingProblem("Product update", "Provider", T0.minusDays(9), InsBrokRules.TRAINING_HOURS_MAX, T0)).isNull();
        assertThat(InsBrokRules.trainingProblem("ab", null, T0, h, T0)).isEqualTo("Say what the training was in a few words");
        assertThat(InsBrokRules.trainingProblem("a".repeat(201), null, T0, h, T0)).isEqualTo("The activity is too long");
        assertThat(InsBrokRules.trainingProblem("a".repeat(200), null, T0, h, T0)).isNull();
        assertThat(InsBrokRules.trainingProblem("Product update", "p".repeat(121), T0, h, T0)).isEqualTo("The provider is too long");
        assertThat(InsBrokRules.trainingProblem("Product update", null, null, h, T0)).isEqualTo("Enter the date it was completed");
        assertThat(InsBrokRules.trainingProblem("Product update", null, T0.plusDays(1), h, T0)).isEqualTo("The date completed cannot be in the future");
        assertThat(InsBrokRules.trainingProblem("Product update", null, T0, null, T0)).isEqualTo("Enter the hours");
        assertThat(InsBrokRules.trainingProblem("Product update", null, T0, java.math.BigDecimal.ZERO, T0)).isEqualTo("Enter the hours");
        assertThat(InsBrokRules.trainingProblem("Product update", null, T0, InsBrokRules.TRAINING_HOURS_MAX.add(java.math.BigDecimal.ONE), T0)).isEqualTo("The hours are too many");
        assertThat(InsBrokRules.trainingProblem("8001015009087", null, T0, h, T0)).isEqualTo("Do not put identity numbers in a training entry");
        assertThat(InsBrokRules.trainingProblem("Product update", "8001015009087", T0, h, T0)).isEqualTo("Do not put identity numbers in a training entry");
        try { InsBrokRules.requireTraining("ab", null, T0, h, T0); throw new AssertionError("accepted"); }
        catch (IllegalArgumentException expected) { /* refused */ }
    }

    @Test
    void aVoidReasonAndTheGovernanceSettingsAreChecked() {
        InsBrokRules.requireVoidReason("Wrong person");
        InsBrokRules.requireVoidReason("r".repeat(500));
        for (String bad : new String[]{null, "ab", "r".repeat(501), "8001015009087"}) {
            try { InsBrokRules.requireVoidReason(bad); throw new AssertionError("accepted " + bad); }
            catch (IllegalArgumentException expected) { /* refused */ }
        }
        InsBrokRules.requireExpiryWindow(14);
        InsBrokRules.requireExpiryWindow(365);
        for (int bad : new int[]{13, 366, 0, -5}) {
            try { InsBrokRules.requireExpiryWindow(bad); throw new AssertionError("accepted " + bad); }
            catch (IllegalArgumentException expected) { /* refused */ }
        }
        assertThat(InsBrokRules.EXPIRY_WINDOW_DEFAULT).isEqualTo(60);
        InsBrokRules.requireYearlyHoursNote(null);
        InsBrokRules.requireYearlyHoursNote(new java.math.BigDecimal("0.5"));
        InsBrokRules.requireYearlyHoursNote(InsBrokRules.TRAINING_HOURS_MAX);
        for (java.math.BigDecimal bad : new java.math.BigDecimal[]{java.math.BigDecimal.ZERO, new java.math.BigDecimal("-1"), InsBrokRules.TRAINING_HOURS_MAX.add(java.math.BigDecimal.ONE)}) {
            try { InsBrokRules.requireYearlyHoursNote(bad); throw new AssertionError("accepted " + bad); }
            catch (IllegalArgumentException expected) { /* refused */ }
        }
    }

    @Test
    void anEndDateIsFlaggedOnlyWhilePassedOrWithinTheWindowAndNeverOnceEnded() {
        assertThat(InsBrokRules.repExpiryState("ACTIVE", null, T0, 60)).isEqualTo("");
        assertThat(InsBrokRules.repExpiryState("ACTIVE", T0.plusDays(61), T0, 60)).isEqualTo("");
        assertThat(InsBrokRules.repExpiryState("ACTIVE", T0.plusDays(60), T0, 60)).isEqualTo("SOON");
        assertThat(InsBrokRules.repExpiryState("SUSPENDED", T0, T0, 60)).isEqualTo("SOON");
        assertThat(InsBrokRules.repExpiryState("ACTIVE", T0.minusDays(1), T0, 60)).isEqualTo("PASSED");
        assertThat(InsBrokRules.repExpiryState("ENDED", T0.minusDays(1), T0, 60)).isEqualTo("");
        assertThat(InsBrokRules.repExpiryState("ENDED", T0.plusDays(5), T0, 60)).isEqualTo("");
    }

    @Test
    void aProductNeedsANameAndATypeOfCover() {
        assertThat(InsBrokRules.productProblem("Comprehensive", "MOTOR", null)).isNull();
        assertThat(InsBrokRules.productProblem("Hi", "OTHER", "n".repeat(500))).isNull();
        assertThat(InsBrokRules.productProblem("n".repeat(100), "MOTOR", null)).isNull();
        assertThat(InsBrokRules.productProblem("A", "MOTOR", null)).isEqualTo("Enter the product name");
        assertThat(InsBrokRules.productProblem("n".repeat(101), "MOTOR", null)).isEqualTo("The product name is too long");
        assertThat(InsBrokRules.productProblem("Comprehensive", "BOAT", null)).isEqualTo("Choose a valid type of cover");
        assertThat(InsBrokRules.productProblem("Comprehensive", null, null)).isEqualTo("Choose a valid type of cover");
        assertThat(InsBrokRules.productProblem("Comprehensive", "MOTOR", "n".repeat(501))).isEqualTo("The note is too long");
        assertThat(InsBrokRules.productProblem("8001015009087", "MOTOR", null)).isEqualTo("Do not put identity numbers on a product");
        assertThat(InsBrokRules.productProblem("Comprehensive", "MOTOR", "8001015009087")).isEqualTo("Do not put identity numbers on a product");
        try { InsBrokRules.requireProduct("A", "MOTOR", null); throw new AssertionError("accepted"); } catch (IllegalArgumentException expected) { /* refused */ }
    }

    @Test
    void aQuoteRequestNeedsATypeOfCoverAndADescription() {
        assertThat(InsBrokRules.quoteRequestProblem("MOTOR", "2021 delivery van")).isNull();
        assertThat(InsBrokRules.quoteRequestProblem("MOTOR", "abc")).isNull();
        assertThat(InsBrokRules.quoteRequestProblem("MOTOR", "d".repeat(300))).isNull();
        assertThat(InsBrokRules.quoteRequestProblem("BOAT", "2021 delivery van")).isEqualTo("Choose a valid type of cover");
        assertThat(InsBrokRules.quoteRequestProblem(null, "2021 delivery van")).isEqualTo("Choose a valid type of cover");
        assertThat(InsBrokRules.quoteRequestProblem("MOTOR", "ab")).isEqualTo("Say what is to be insured in a few words");
        assertThat(InsBrokRules.quoteRequestProblem("MOTOR", "d".repeat(301))).isEqualTo("The description is too long");
        assertThat(InsBrokRules.quoteRequestProblem("MOTOR", "8001015009087")).isEqualTo("Do not put identity numbers in a quote request");
        try { InsBrokRules.requireQuoteRequest("MOTOR", "ab"); throw new AssertionError("accepted"); } catch (IllegalArgumentException expected) { /* refused */ }
    }

    private static String quote(String prem, String freq, String excess, String sum, LocalDate received, LocalDate valid, String limits, String excl, String cond, String ben, String note) {
        return InsBrokRules.quoteProblem(prem == null ? null : new java.math.BigDecimal(prem), freq, excess == null ? null : new java.math.BigDecimal(excess),
                sum == null ? null : new java.math.BigDecimal(sum), received, valid, limits, excl, cond, ben, note, T0);
    }

    @Test
    void aQuoteNeedsAPremiumAFrequencyAndADateReceived() {
        assertThat(quote("1850", "MONTHLY", "5000", "1200000", T0, T0.plusDays(30), null, null, null, null, null)).isNull();
        assertThat(quote("0.01", "ANNUAL", null, null, T0.minusDays(2), null, null, null, null, null, null)).isNull();
        assertThat(quote(null, "MONTHLY", null, null, T0, null, null, null, null, null, null)).isEqualTo("Enter the premium");
        assertThat(quote("0", "MONTHLY", null, null, T0, null, null, null, null, null, null)).isEqualTo("Enter the premium");
        assertThat(quote("1000000001", "MONTHLY", null, null, T0, null, null, null, null, null, null)).isEqualTo("The premium is too large");
        assertThat(quote("1000000000", "MONTHLY", null, null, T0, null, null, null, null, null, null)).isNull();
        assertThat(quote("100", null, null, null, T0, null, null, null, null, null, null)).isEqualTo("Choose a valid premium frequency");
        assertThat(quote("100", "WEEKLY", null, null, T0, null, null, null, null, null, null)).isEqualTo("Choose a valid premium frequency");
        assertThat(quote("100", "MONTHLY", "-1", null, T0, null, null, null, null, null, null)).isEqualTo("The excess must be 0 or more");
        assertThat(quote("100", "MONTHLY", "0", null, T0, null, null, null, null, null, null)).isNull();
        assertThat(quote("100", "MONTHLY", null, "0", T0, null, null, null, null, null, null)).isEqualTo("The sum insured must be above 0");
        assertThat(quote("100", "MONTHLY", null, null, null, null, null, null, null, null, null)).isEqualTo("Enter the date the quote was received");
        assertThat(quote("100", "MONTHLY", null, null, T0.plusDays(1), null, null, null, null, null, null)).isEqualTo("The date received cannot be in the future");
        assertThat(quote("100", "MONTHLY", null, null, T0, T0.minusDays(1), null, null, null, null, null)).isEqualTo("The quote cannot be valid until before it was received");
        assertThat(quote("100", "MONTHLY", null, null, T0, T0, null, null, null, null, null)).isNull();
    }

    @Test
    void aQuotesNotesAreLimitedAndRefuseIdentityNumbers() {
        assertThat(quote("100", "MONTHLY", null, null, T0, null, "l".repeat(500), "e".repeat(1000), "c".repeat(1000), "b".repeat(1000), "n".repeat(500))).isNull();
        assertThat(quote("100", "MONTHLY", null, null, T0, null, "l".repeat(501), null, null, null, null)).isEqualTo("A note is too long");
        assertThat(quote("100", "MONTHLY", null, null, T0, null, null, "e".repeat(1001), null, null, null)).isEqualTo("A note is too long");
        assertThat(quote("100", "MONTHLY", null, null, T0, null, null, null, "c".repeat(1001), null, null)).isEqualTo("A note is too long");
        assertThat(quote("100", "MONTHLY", null, null, T0, null, null, null, null, "b".repeat(1001), null)).isEqualTo("A note is too long");
        assertThat(quote("100", "MONTHLY", null, null, T0, null, null, null, null, null, "n".repeat(501))).isEqualTo("A note is too long");
        String id = "Do not put identity numbers in a quote";
        assertThat(quote("100", "MONTHLY", null, null, T0, null, "8001015009087", null, null, null, null)).isEqualTo(id);
        assertThat(quote("100", "MONTHLY", null, null, T0, null, null, "8001015009087", null, null, null)).isEqualTo(id);
        assertThat(quote("100", "MONTHLY", null, null, T0, null, null, null, "8001015009087", null, null)).isEqualTo(id);
        assertThat(quote("100", "MONTHLY", null, null, T0, null, null, null, null, "8001015009087", null)).isEqualTo(id);
        assertThat(quote("100", "MONTHLY", null, null, T0, null, null, null, null, null, "8001015009087")).isEqualTo(id);
        try { InsBrokRules.requireQuote(null, "MONTHLY", null, null, T0, null, null, null, null, null, null, T0); throw new AssertionError("accepted"); } catch (IllegalArgumentException expected) { /* refused */ }
    }

    @Test
    void aQuoteRequestMovesForwardOneStepAndTheEndsAreFinal() {
        String[][] ok = {{"REQUESTED", "SUBMITTED"}, {"SUBMITTED", "RECEIVED"}, {"RECEIVED", "PRESENTED"}, {"PRESENTED", "ACCEPTED"},
            {"REQUESTED", "DECLINED"}, {"SUBMITTED", "EXPIRED"}, {"RECEIVED", "DECLINED"}, {"PRESENTED", "EXPIRED"}, {"PRESENTED", "DECLINED"}, {"REQUESTED", "EXPIRED"}, {"SUBMITTED", "DECLINED"}, {"RECEIVED", "EXPIRED"}};
        for (String[] m : ok) assertThat(InsBrokRules.quoteMoveAllowed(m[0], m[1])).as(m[0] + ">" + m[1]).isTrue();
        String[][] bad = {{"REQUESTED", "RECEIVED"}, {"REQUESTED", "PRESENTED"}, {"REQUESTED", "ACCEPTED"}, {"SUBMITTED", "PRESENTED"}, {"SUBMITTED", "ACCEPTED"}, {"RECEIVED", "ACCEPTED"},
            {"RECEIVED", "SUBMITTED"}, {"PRESENTED", "RECEIVED"}, {"SUBMITTED", "REQUESTED"}, {"ACCEPTED", "DECLINED"}, {"DECLINED", "REQUESTED"}, {"EXPIRED", "SUBMITTED"}, {"ACCEPTED", "EXPIRED"}, {"REQUESTED", "REQUESTED"}};
        for (String[] m : bad) assertThat(InsBrokRules.quoteMoveAllowed(m[0], m[1])).as(m[0] + ">" + m[1]).isFalse();
        assertThat(InsBrokRules.quoteMoveAllowed(null, "SUBMITTED")).isFalse();
        assertThat(InsBrokRules.quoteMoveAllowed("REQUESTED", null)).isFalse();
        assertThat(InsBrokRules.QUOTE_STEPS.size()).isEqualTo(7);
    }

    @Test
    void receivedAndPresentedNeedAQuoteAndDecliningNeedsANote() {
        InsBrokRules.requireQuoteMove("SUBMITTED", "RECEIVED", 1, null);
        InsBrokRules.requireQuoteMove("RECEIVED", "PRESENTED", 2, null);
        InsBrokRules.requireQuoteMove("PRESENTED", "ACCEPTED", 2, null);
        InsBrokRules.requireQuoteMove("REQUESTED", "SUBMITTED", 0, null);
        InsBrokRules.requireQuoteMove("REQUESTED", "EXPIRED", 0, null);
        InsBrokRules.requireQuoteMove("RECEIVED", "DECLINED", 1, "Client found cover elsewhere");
        for (String[] m : new String[][]{{"SUBMITTED", "RECEIVED"}, {"RECEIVED", "PRESENTED"}}) {
            try { InsBrokRules.requireQuoteMove(m[0], m[1], 0, null); throw new AssertionError("accepted " + m[1]); } catch (IllegalArgumentException expected) { /* refused */ }
        }
        for (String n : new String[]{null, "ab", "x".repeat(501), "8001015009087"}) {
            try { InsBrokRules.requireQuoteMove("RECEIVED", "DECLINED", 1, n); throw new AssertionError("accepted " + n); } catch (IllegalArgumentException expected) { /* refused */ }
        }
        InsBrokRules.requireQuoteMove("RECEIVED", "DECLINED", 1, "x".repeat(500));
        try { InsBrokRules.requireQuoteMove("ACCEPTED", "DECLINED", 1, "reason"); throw new AssertionError("accepted"); } catch (IllegalStateException expected) { /* refused */ }
    }

    @Test
    void quotesAreEditableOnlyWhileSubmittedOrReceivedAndAcceptableOnlyInDate() {
        assertThat(InsBrokRules.quotesEditable("SUBMITTED")).isTrue();
        assertThat(InsBrokRules.quotesEditable("RECEIVED")).isTrue();
        for (String s : new String[]{"REQUESTED", "PRESENTED", "ACCEPTED", "DECLINED", "EXPIRED", null}) assertThat(InsBrokRules.quotesEditable(s)).as(String.valueOf(s)).isFalse();
        assertThat(InsBrokRules.quoteStillValid(null, T0)).isTrue();
        assertThat(InsBrokRules.quoteStillValid(T0, T0)).isTrue();
        assertThat(InsBrokRules.quoteStillValid(T0.plusDays(1), T0)).isTrue();
        assertThat(InsBrokRules.quoteStillValid(T0.minusDays(1), T0)).isFalse();
    }

    private static String advice(String kind, java.time.LocalDate on, String needs, String cover, String summary, String decision, boolean corr, String note) {
        return InsBrokRules.adviceProblem(kind, on, needs, cover, summary, decision, corr, note, T0);
    }

    @Test
    void aNeedsRecordNeedsWhatWasDiscussedAndHoldsNoAdvice() {
        assertThat(advice("NEEDS", T0, "Fleet of three vans", "Comprehensive", null, null, false, null)).isNull();
        assertThat(advice("NEEDS", T0, "Fleet of three vans", null, null, null, false, null)).isNull();
        assertThat(advice("NEEDS", T0, "ab", null, null, null, false, null)).isEqualTo("Say what was discussed");
        assertThat(advice("NEEDS", T0, null, null, null, null, false, null)).isEqualTo("Say what was discussed");
        assertThat(advice("NEEDS", T0, "abc", null, null, null, false, null)).isNull();
        assertThat(advice("NEEDS", T0, "Fleet", null, "Take cover A", null, false, null)).isEqualTo("A needs record holds no advice summary");
        assertThat(advice("NEEDS", T0, "Fleet", null, null, "ACCEPTED", false, null)).isEqualTo("A needs record holds no client decision");
    }

    @Test
    void anAdviceRecordNeedsASummaryAndADecisionAndHoldsNoNeeds() {
        assertThat(advice("ADVICE", T0, null, null, "Recommended cover A", "ACCEPTED", false, null)).isNull();
        for (String d : new String[]{"ACCEPTED", "DECLINED", "DEFERRED"}) assertThat(advice("ADVICE", T0, null, null, "Advice given", d, false, null)).isNull();
        assertThat(advice("ADVICE", T0, null, null, "ab", "ACCEPTED", false, null)).isEqualTo("Say what advice was given");
        assertThat(advice("ADVICE", T0, null, null, null, "ACCEPTED", false, null)).isEqualTo("Say what advice was given");
        assertThat(advice("ADVICE", T0, null, null, "Advice given", null, false, null)).isEqualTo("Choose the client's decision");
        assertThat(advice("ADVICE", T0, null, null, "Advice given", "MAYBE", false, null)).isEqualTo("Choose the client's decision");
        assertThat(advice("ADVICE", T0, "Fleet", null, "Advice given", "ACCEPTED", false, null)).isEqualTo("An advice record holds no needs text");
        assertThat(advice("ADVICE", T0, null, "Cover A", "Advice given", "ACCEPTED", false, null)).isEqualTo("An advice record holds no needs text");
    }

    @Test
    void theKindAndDateAreChecked() {
        assertThat(advice(null, T0, "Fleet", null, null, null, false, null)).isEqualTo("Choose needs analysis or advice");
        assertThat(advice("OTHER", T0, "Fleet", null, null, null, false, null)).isEqualTo("Choose needs analysis or advice");
        assertThat(advice("NEEDS", null, "Fleet", null, null, null, false, null)).isEqualTo("Enter the date");
        assertThat(advice("NEEDS", T0.plusDays(1), "Fleet", null, null, null, false, null)).isEqualTo("The date cannot be in the future");
        assertThat(advice("NEEDS", T0.minusYears(3), "Fleet", null, null, null, false, null)).isNull();
    }

    @Test
    void textLengthsAreLimitedAndIdentityNumbersRefused() {
        assertThat(advice("NEEDS", T0, "n".repeat(2000), "c".repeat(1000), null, null, false, null)).isNull();
        assertThat(advice("NEEDS", T0, "n".repeat(2001), null, null, null, false, null)).isEqualTo("The needs text is too long");
        assertThat(advice("NEEDS", T0, "Fleet", "c".repeat(1001), null, null, false, null)).isEqualTo("The cover considered is too long");
        assertThat(advice("ADVICE", T0, null, null, "s".repeat(2000), "ACCEPTED", false, null)).isNull();
        assertThat(advice("ADVICE", T0, null, null, "s".repeat(2001), "ACCEPTED", false, null)).isEqualTo("The advice summary is too long");
        String id = "Id 8001015009087";
        assertThat(advice("NEEDS", T0, id, null, null, null, false, null)).isEqualTo("Do not put identity numbers in a record");
        assertThat(advice("NEEDS", T0, "Fleet", id, null, null, false, null)).isEqualTo("Do not put identity numbers in a record");
        assertThat(advice("ADVICE", T0, null, null, id, "ACCEPTED", false, null)).isEqualTo("Do not put identity numbers in a record");
        assertThat(advice("NEEDS", T0, "Fleet", null, null, null, true, id)).isEqualTo("Do not put identity numbers in a record");
    }

    @Test
    void aCorrectionNeedsANoteAndOnlyACorrectionHasOne() {
        assertThat(advice("NEEDS", T0, "Fleet of four", null, null, null, true, "Wrong number of vans")).isNull();
        assertThat(advice("NEEDS", T0, "Fleet of four", null, null, null, true, "ab")).isEqualTo("Say what this corrects");
        assertThat(advice("NEEDS", T0, "Fleet of four", null, null, null, true, null)).isEqualTo("Say what this corrects");
        assertThat(advice("NEEDS", T0, "Fleet of four", null, null, null, true, "abc")).isNull();
        assertThat(advice("NEEDS", T0, "Fleet of four", null, null, null, true, "n".repeat(500))).isNull();
        assertThat(advice("NEEDS", T0, "Fleet of four", null, null, null, true, "n".repeat(501))).isEqualTo("The correction note is too long");
        assertThat(advice("NEEDS", T0, "Fleet", null, null, null, false, "A note")).isEqualTo("Only a correction carries a correction note");
        assertThat(advice("NEEDS", T0, "Fleet", null, null, null, false, "  ")).isNull();
    }

    @Test
    void requireAdviceThrowsTheSameProblem() {
        String msg = null;
        try { InsBrokRules.requireAdvice("NEEDS", T0, "ab", null, null, null, false, null, T0); } catch (IllegalArgumentException e) { msg = e.getMessage(); }
        assertThat(msg).isEqualTo("Say what was discussed");
        InsBrokRules.requireAdvice("NEEDS", T0, "Fleet", null, null, null, false, null, T0);
    }

    private static final java.util.UUID C1 = new java.util.UUID(0, 1), C2 = new java.util.UUID(0, 2), I1 = new java.util.UUID(1, 1), I2 = new java.util.UUID(1, 2), A1 = new java.util.UUID(2, 1);

    private static InsBrokRules.IncomeFact fact(java.util.UUID c, java.util.UUID i, java.util.UUID a, String kind, String amount) {
        return new InsBrokRules.IncomeFact(c, i, a, kind, new java.math.BigDecimal(amount));
    }

    @Test
    void theIncomeRangeNeedsBothDatesInOrderWithinTenYears() {
        assertThat(InsBrokRules.incomeRangeProblem(T0.minusDays(30), T0)).isNull();
        assertThat(InsBrokRules.incomeRangeProblem(T0, T0)).isNull();
        assertThat(InsBrokRules.incomeRangeProblem(null, T0)).isEqualTo("Choose the dates to report on");
        assertThat(InsBrokRules.incomeRangeProblem(T0, null)).isEqualTo("Choose the dates to report on");
        assertThat(InsBrokRules.incomeRangeProblem(T0, T0.minusDays(1))).isEqualTo("The end date cannot be before the start date");
        assertThat(InsBrokRules.incomeRangeProblem(T0.minusDays(3659), T0)).isNull();
        assertThat(InsBrokRules.incomeRangeProblem(T0.minusDays(3660), T0)).isEqualTo("Choose a range of ten years or less");
        String msg = null;
        try { InsBrokRules.requireIncomeRange(null, null); } catch (IllegalArgumentException e) { msg = e.getMessage(); }
        assertThat(msg).isEqualTo("Choose the dates to report on");
    }

    @Test
    void theRollupAddsEachKindByTheChosenGroupAndNothingElse() {
        java.util.List<InsBrokRules.IncomeFact> facts = java.util.List.of(
                fact(C1, I1, A1, "INSURER_COMMISSION", "100.00"), fact(C1, I2, A1, "INSURER_COMMISSION", "50.50"), fact(C2, I1, null, "INSURER_COMMISSION", "20.00"),
                fact(C1, I1, A1, "FEE_CHARGED", "300.00"), fact(C1, I1, A1, "FEE_PAID", "120.00"), fact(C2, null, null, "FEE_WAIVED", "10.00"),
                fact(C1, I1, A1, "CLAWBACK", "30.00"), fact(C1, I1, A1, "UNKNOWN_KIND", "999.00"));
        java.util.List<InsBrokRules.IncomeRow> byClient = InsBrokRules.incomeRollup(facts, "CLIENT");
        assertThat(byClient.size()).isEqualTo(2);
        assertThat(byClient.get(0).key()).isEqualTo(C1);
        assertThat(byClient.get(0).totals().get("INSURER_COMMISSION").toPlainString()).isEqualTo("150.50");
        assertThat(byClient.get(0).totals().get("FEE_CHARGED").toPlainString()).isEqualTo("300.00");
        assertThat(byClient.get(0).totals().get("FEE_PAID").toPlainString()).isEqualTo("120.00");
        assertThat(byClient.get(0).totals().get("CLAWBACK").toPlainString()).isEqualTo("30.00");
        assertThat(byClient.get(0).totals().get("FEE_WAIVED").signum()).isEqualTo(0);
        assertThat(byClient.get(0).totals().containsKey("UNKNOWN_KIND")).isFalse();
        assertThat(byClient.get(0).totals().size()).isEqualTo(InsBrokRules.INCOME_KINDS.size());
        assertThat(byClient.get(1).key()).isEqualTo(C2);
        assertThat(byClient.get(1).totals().get("INSURER_COMMISSION").toPlainString()).isEqualTo("20.00");
        assertThat(byClient.get(1).totals().get("FEE_WAIVED").toPlainString()).isEqualTo("10.00");
        java.util.List<InsBrokRules.IncomeRow> byInsurer = InsBrokRules.incomeRollup(facts, "INSURER");
        assertThat(byInsurer.size()).isEqualTo(3);
        assertThat(byInsurer.get(0).key()).isEqualTo(I1);
        assertThat(byInsurer.get(0).totals().get("INSURER_COMMISSION").toPlainString()).isEqualTo("120.00");
        boolean hasNone = false;
        for (InsBrokRules.IncomeRow r : byInsurer) if (r.key() == null) hasNone = true;
        assertThat(hasNone).isTrue();
        java.util.List<InsBrokRules.IncomeRow> byAdviser = InsBrokRules.incomeRollup(facts, "ADVISER");
        assertThat(byAdviser.size()).isEqualTo(2);
        assertThat(byAdviser.get(0).key()).isEqualTo(A1);
        assertThat(byAdviser.get(0).totals().get("INSURER_COMMISSION").toPlainString()).isEqualTo("150.50");
        assertThat(byAdviser.get(1).key() == null).isTrue();
    }

    @Test
    void theRollupRefusesAnUnknownGroupAndSkipsEmptyAmounts() {
        String msg = null;
        try { InsBrokRules.incomeRollup(java.util.List.of(), "BRANCH"); } catch (IllegalArgumentException e) { msg = e.getMessage(); }
        assertThat(msg).isEqualTo("Group by client, insurer or adviser");
        msg = null;
        try { InsBrokRules.incomeRollup(java.util.List.of(), null); } catch (IllegalArgumentException e) { msg = e.getMessage(); }
        assertThat(msg).isEqualTo("Group by client, insurer or adviser");
        assertThat(InsBrokRules.incomeRollup(java.util.List.of(), "CLIENT").isEmpty()).isTrue();
        assertThat(InsBrokRules.incomeRollup(java.util.List.of(new InsBrokRules.IncomeFact(C1, I1, A1, "FEE_PAID", null)), "CLIENT").isEmpty()).isTrue();
    }

    @Test
    void theRollupOrdersBiggestFirstEvenWhenTheBiggestIsANegative() {
        java.util.List<InsBrokRules.IncomeRow> rows = InsBrokRules.incomeRollup(java.util.List.of(
                fact(C1, I1, A1, "FEE_PAID", "10.00"), fact(C2, I1, A1, "INSURER_COMMISSION", "-500.00")), "CLIENT");
        assertThat(rows.get(0).key()).isEqualTo(C2);
    }

    @Test
    void theTotalsAndTheNotYetReceivedFigureAreSimpleSums() {
        java.util.List<InsBrokRules.IncomeFact> facts = java.util.List.of(
                fact(C1, I1, A1, "EXPECTED", "1000.00"), fact(C2, I1, A1, "EXPECTED", "500.00"), fact(C1, I1, A1, "EXPECTED_RECEIVED", "400.00"), fact(C1, I1, A1, "FEE_PAID", "5.00"));
        java.util.Map<String, java.math.BigDecimal> t = InsBrokRules.incomeTotals(facts);
        assertThat(t.get("EXPECTED").toPlainString()).isEqualTo("1500.00");
        assertThat(t.get("EXPECTED_RECEIVED").toPlainString()).isEqualTo("400.00");
        assertThat(InsBrokRules.notYetReceived(t).toPlainString()).isEqualTo("1100.00");
        assertThat(InsBrokRules.notYetReceived(InsBrokRules.incomeTotals(java.util.List.of(fact(C1, I1, A1, "EXPECTED_RECEIVED", "50.00")))).toPlainString()).isEqualTo("-50.00");
        assertThat(InsBrokRules.incomeTotals(java.util.List.of()).get("FEE_PAID").signum()).isEqualTo(0);
        assertThat(InsBrokRules.INCOME_KINDS.contains("PROFIT") || InsBrokRules.INCOME_KINDS.contains("MARGIN") || InsBrokRules.INCOME_KINDS.contains("COST")).isFalse();
    }

    @Test
    void aStatementFileNeedsLinesWithinTheLimitAndNamesTheBadLine() {
        java.util.List<String> nums = java.util.List.of("A", "B"), desc = java.util.Arrays.asList(null, null);
        InsBrokRules.requireStatementUpload(java.util.List.of(d("10"), d("-5")), nums, desc);
        assertThrows(IllegalArgumentException.class, () -> InsBrokRules.requireStatementUpload(java.util.List.of(), java.util.List.of(), java.util.List.of()));
        assertThrows(IllegalArgumentException.class, () -> InsBrokRules.requireStatementUpload(null, nums, desc));
        String msg = "";
        try { InsBrokRules.requireStatementUpload(java.util.List.of(d("10"), d("0")), nums, desc); } catch (IllegalArgumentException e) { msg = e.getMessage(); }
        assertThat(msg.startsWith("Line 2: ")).isTrue();
        java.util.List<BigDecimal> many = new java.util.ArrayList<>(); java.util.List<String> n500 = new java.util.ArrayList<>(), d500 = new java.util.ArrayList<>();
        for (int i = 0; i < 501; i++) { many.add(d("1")); n500.add("P"); d500.add(null); }
        InsBrokRules.requireStatementUpload(many.subList(0, 500), n500.subList(0, 500), d500.subList(0, 500));
        assertThrows(IllegalArgumentException.class, () -> InsBrokRules.requireStatementUpload(many, n500, d500));
        assertThat(InsBrokRules.STATEMENT_UPLOAD_MAX).isEqualTo(500);
    }
}
