package za.co.handyflow.platform.supplychain.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static za.co.handyflow.platform.supplychain.application.internal.StockCountRules.*;

class StockCountRulesTest {

    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static final BigDecimal R500 = DEFAULT_THRESHOLD;

    @Test void varianceIsCountedMinusExpected() {
        assertThat(variance(d("7"), d("10"))).isEqualByComparingTo("-3");
        assertThat(variance(d("12"), d("10"))).isEqualByComparingTo("2");
        assertThatThrownBy(() -> variance(d("-1"), d("10"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> variance(null, d("10"))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test void amountIsSignedAtTheSnapshotCostAndNullWithoutACost() {
        assertThat(amount(d("-3"), d("12.345"))).isEqualByComparingTo("-37.04");
        assertThat(amount(d("2"), null)).isNull();
    }

    @Test void r500AndAboveNeedsAManagerBelowDoesNot() {
        assertThat(decide(d("-5"), d("-499.99"), R500, "MISCOUNT", false, false).lineStatus()).isEqualTo(AUTO_ACCEPTED);
        var at = decide(d("-5"), d("-500.00"), R500, "MISCOUNT", false, false);
        assertThat(at.needsReview()).isTrue();
        assertThat(at.reasons()).containsExactly(HIGH_VALUE);
        assertThat(decide(d("5"), d("500.01"), R500, "MISCOUNT", false, false).needsReview()).isTrue();   // a surplus counts the same
    }

    @Test void theThresholdUsesTheAbsoluteValue() {
        assertThat(decide(d("-1"), d("-900"), R500, "MISCOUNT", false, false).needsReview()).isTrue();
        assertThat(decide(d("1"), d("900"), R500, "MISCOUNT", false, false).needsReview()).isTrue();
    }

    @Test void aDifferentThresholdIsHonoured() {
        assertThat(decide(d("-1"), d("-100"), d("100"), "MISCOUNT", false, false).needsReview()).isTrue();
        assertThat(decide(d("-1"), d("-100"), d("100.01"), "MISCOUNT", false, false).needsReview()).isFalse();
        assertThat(decide(d("-1"), d("-0.01"), BigDecimal.ZERO, "MISCOUNT", false, false).needsReview()).isTrue();
    }

    @Test void suspectedTheftFraudControlledAndRepeatedNeedAManagerAtAnyValue() {
        assertThat(decide(d("-1"), d("-1.00"), R500, SUSPECTED_THEFT, false, false).reasons()).containsExactly(SUSPECTED_THEFT);
        assertThat(decide(d("-1"), d("-1.00"), R500, SUSPECTED_FRAUD, false, false).reasons()).containsExactly(SUSPECTED_FRAUD);
        assertThat(decide(d("-1"), d("-1.00"), R500, "MISCOUNT", true, false).reasons()).containsExactly(CONTROLLED_ITEM);
        assertThat(decide(d("-1"), d("-1.00"), R500, "MISCOUNT", false, true).reasons()).containsExactly(REPEATED_VARIANCE);
    }

    @Test void everyReasonThatAppliesIsKept() {
        var dec = decide(d("-9"), d("-900"), R500, SUSPECTED_THEFT, true, true);
        assertThat(dec.reasons()).containsExactly(HIGH_VALUE, SUSPECTED_THEFT, CONTROLLED_ITEM, REPEATED_VARIANCE);
    }

    @Test void aVarianceWithNoKnownCostGoesToAManagerNotThroughTheDoor() {
        assertThat(decide(d("-1"), null, R500, "MISCOUNT", false, false).reasons()).containsExactly(VALUE_UNKNOWN);
    }

    @Test void noVarianceNeedsNothingEvenForAControlledItem() {
        assertThat(decide(BigDecimal.ZERO, BigDecimal.ZERO, R500, null, true, true).lineStatus()).isEqualTo(NO_VARIANCE);
    }

    @Test void repeatedMeansTheSameItemVariedInEachOfTheLastNCountsIncludingThisOne() {
        assertThat(repeated(true, List.of(true, true), 3)).isTrue();
        assertThat(repeated(true, List.of(true, false), 3)).isFalse();
        assertThat(repeated(true, List.of(true), 3)).isFalse();          // not enough history is not "repeated"
        assertThat(repeated(false, List.of(true, true), 3)).isFalse();   // this count had no variance
        assertThat(repeated(true, List.of(true, true, false), 3)).isTrue(); // only the latest n-1 earlier counts matter
        assertThat(repeated(true, List.of(), 1)).isTrue();
        assertThat(repeated(true, null, 3)).isFalse();
    }

    @Test void aVarianceNeedsARecognisedReason() {
        assertThat(reasonProblem(d("-1"), null)).isNotNull();
        assertThat(reasonProblem(d("-1"), " ")).isNotNull();
        assertThat(reasonProblem(d("-1"), "BECAUSE")).isNotNull();
        assertThat(reasonProblem(d("-1"), "MISCOUNT")).isNull();
        assertThat(reasonProblem(BigDecimal.ZERO, null)).isNull();
    }

    @Test void theCounterCannotApproveTheirOwnCountAndOthersNeedThePermission() {
        UUID counter = UUID.randomUUID(), other = UUID.randomUUID();
        assertThat(reviewerProblem(counter, counter, true)).contains("someone else");
        assertThat(reviewerProblem(other, counter, false)).contains("permission");
        assertThat(reviewerProblem(other, counter, true)).isNull();
    }

    @Test void aRejectionNeedsAReason() {
        assertThat(rejectionProblem(null)).isNotNull();
        assertThat(rejectionProblem("  ")).isNotNull();
        assertThat(rejectionProblem("Recount the back store")).isNull();
    }

    @Test void anAdjustmentAddsTheVarianceToWhatIsOnHandNowSoASaleIsKept() {
        // Snapshot 10, counted 8 (variance -2). Two more were sold while the count waited, so 8 are on hand now.
        assertThat(adjustedQuantity(d("8"), d("-2"))).isEqualByComparingTo("6");   // not "set to 8"
        assertThat(adjustedQuantity(d("8"), d("3"))).isEqualByComparingTo("11");
    }

    @Test void anAdjustmentThatWouldGoBelowZeroOrRunTwiceIsRefused() {
        assertThat(applyProblem(d("1"), d("-2"), false)).contains("Count this item again");
        assertThat(applyProblem(d("2"), d("-2"), false)).isNull();      // exactly to zero is fine
        assertThat(applyProblem(d("5"), d("-2"), true)).contains("already been applied");
    }

    @Test void aBlindCountHidesTheExpectedQuantityFromTheCounterUntilSubmitted() {
        assertThat(showsExpected(false, DRAFT, false)).isTrue();
        assertThat(showsExpected(true, DRAFT, false)).isFalse();
        assertThat(showsExpected(true, DRAFT, true)).isTrue();            // a reviewer may see it
        assertThat(showsExpected(true, SUBMITTED, false)).isTrue();
        assertThat(showsExpected(true, CLOSED, false)).isTrue();
    }

    @Test void aCountClosesAtSubmitOnlyWhenNothingNeedsAManager() {
        var ok = new Decision(AUTO_ACCEPTED, List.of());
        var none = new Decision(NO_VARIANCE, List.of());
        var review = new Decision(NEEDS_REVIEW, List.of(HIGH_VALUE));
        assertThat(statusAfterSubmit(List.of(ok, none))).isEqualTo(CLOSED);
        assertThat(statusAfterSubmit(List.of(ok, review))).isEqualTo(SUBMITTED);
        assertThat(statusAfterSubmit(List.of())).isEqualTo(CLOSED);
    }

    @Test void aCountClosesAfterReviewWhenNoLineIsStillWaitingAndARejectedLineDoesNotHoldItOpen() {
        assertThat(statusAfterReview(List.of(APPROVED, REJECTED_INVESTIGATE, AUTO_ACCEPTED))).isEqualTo(CLOSED);
        assertThat(statusAfterReview(List.of(APPROVED, NEEDS_REVIEW))).isEqualTo(SUBMITTED);
    }

    @Test void thresholdMustBeANumberNotBelowZero() {
        assertThat(thresholdProblem(null)).isNotNull();
        assertThat(thresholdProblem(d("-0.01"))).isNotNull();
        assertThat(thresholdProblem(BigDecimal.ZERO)).isNull();
        assertThat(thresholdProblem(R500)).isNull();
    }

    @Test void openingStockMaySetAQuantityOnlyWhereThereIsNoHistory() {
        assertThat(openingStockProblem(false, d("5"))).isNull();
        assertThat(openingStockProblem(true, d("5"))).isEqualTo(OPENING_REFUSED);
        assertThat(openingStockProblem(true, d("-5"))).isEqualTo(OPENING_REFUSED);
    }

    @Test void openingStockStillMayChangeLevelsWithTheQuantityUnchanged() {
        assertThat(openingStockProblem(true, BigDecimal.ZERO)).isNull();
        assertThat(openingStockProblem(true, null)).isNull();
    }
}
