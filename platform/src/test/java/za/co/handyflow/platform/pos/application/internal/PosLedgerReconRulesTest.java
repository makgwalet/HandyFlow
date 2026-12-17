package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.pos.application.internal.PosLedgerReconRules.Bucket;
import za.co.handyflow.platform.pos.application.internal.PosLedgerReconRules.Row;
import za.co.handyflow.platform.pos.application.internal.PosLedgerReconRules.Shift;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class PosLedgerReconRulesTest {

    private static BigDecimal d(String v) { return new BigDecimal(v); }
    private static Row sale(UUID shift, String tender, long n, String total) { return new Row(shift, tender, n, d(total), d("0"), false); }
    private static Row refund(UUID shift, String tender, long n, String total) { return new Row(shift, tender, n, d(total), d("0"), true); }
    private static Shift closed(UUID id, String no, String journal) { return new Shift(id, no, "CLOSED", journal, journal == null ? null : "x"); }

    @Test void aSaleIsClassifiedByItsShiftAndHowThePostWent() {
        assertThat(PosLedgerReconRules.classify(false, null, null)).isEqualTo(Bucket.NO_SHIFT);
        assertThat(PosLedgerReconRules.classify(true, "OPEN", null)).isEqualTo(Bucket.NOT_YET_DUE);
        assertThat(PosLedgerReconRules.classify(true, "CLOSED", null)).isEqualTo(Bucket.NEVER_ATTEMPTED);
        assertThat(PosLedgerReconRules.classify(true, "CLOSED", " ")).isEqualTo(Bucket.NEVER_ATTEMPTED);
        assertThat(PosLedgerReconRules.classify(true, "CLOSED", "POSTED")).isEqualTo(Bucket.POSTED);
        assertThat(PosLedgerReconRules.classify(true, "CLOSED", "NOT_DUE")).isEqualTo(Bucket.NOTHING_TO_POST);
        assertThat(PosLedgerReconRules.classify(true, "CLOSED", "SKIPPED")).isEqualTo(Bucket.SKIPPED);
        assertThat(PosLedgerReconRules.classify(true, "CLOSED", "FAILED")).isEqualTo(Bucket.FAILED);
    }

    @Test void anUnknownStatusIsNeverTreatedAsPosted() {
        assertThat(PosLedgerReconRules.classify(true, "CLOSED", "SOMETHING_NEW")).isEqualTo(Bucket.NEVER_ATTEMPTED);
    }

    @Test void onlyFailedNeverAttemptedAndNoShiftNeedAction() {
        for (Bucket b : Bucket.values()) {
            boolean expected = b == Bucket.FAILED || b == Bucket.NEVER_ATTEMPTED || b == Bucket.NO_SHIFT;
            assertThat(b.notInLedger()).as(b.name()).isEqualTo(expected);
        }
    }

    @Test void totalsAreGroupedPerBucketAndTenderWithRefundsTakenOff() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        var rows = List.of(sale(a, "CASH", 3, "300.00"), sale(a, "CARD", 2, "200.00"), refund(a, "CASH", 1, "50.00"),
                sale(b, "CARD", 4, "400.00"), sale(null, "EFT", 1, "75.00"));
        var res = PosLedgerReconRules.build(rows, Map.of(a, closed(a, "S1", "POSTED"), b, closed(b, "S2", "FAILED")));

        var posted = res.buckets().stream().filter(x -> x.bucket() == Bucket.POSTED).findFirst().orElseThrow();
        assertThat(posted.salesTotal()).isEqualByComparingTo("500.00");
        assertThat(posted.refundsTotal()).isEqualByComparingTo("50.00");
        assertThat(posted.net()).isEqualByComparingTo("450.00");
        assertThat(posted.shifts()).isEqualTo(1);
        assertThat(res.notInLedgerNet()).isEqualByComparingTo("475.00");   // failed 400 + no shift 75
        assertThat(res.tenders()).anySatisfy(t -> {
            assertThat(t.bucket()).isEqualTo(Bucket.NO_SHIFT);
            assertThat(t.tender()).isEqualTo("EFT");
            assertThat(t.net()).isEqualByComparingTo("75.00");
        });
    }

    @Test void aShiftWeCouldNotReadIsNeverCountedAsPosted() {
        UUID ghost = UUID.randomUUID();
        var res = PosLedgerReconRules.build(List.of(sale(ghost, "CASH", 1, "10.00")), Map.of());
        assertThat(res.buckets()).singleElement().satisfies(x -> assertThat(x.bucket()).isEqualTo(Bucket.NO_SHIFT));
    }

    @Test void shiftsThatNeedActionComeFirst() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        var res = PosLedgerReconRules.build(List.of(sale(a, "CASH", 1, "10.00"), sale(b, "CASH", 1, "20.00")),
                Map.of(a, closed(a, "S1", "POSTED"), b, closed(b, "S2", "FAILED")));
        assertThat(res.shifts()).extracting(PosLedgerReconRules.ShiftLine::number).containsExactly("S2", "S1");
    }

    @Test void nothingToReportGivesEmptyLists() {
        var res = PosLedgerReconRules.build(List.of(), Map.of());
        assertThat(res.buckets()).isEmpty();
        assertThat(res.shifts()).isEmpty();
        assertThat(res.notInLedgerNet()).isEqualByComparingTo("0");
    }

    @Test void theConfirmedJournalNumberIsCarriedToTheShiftLine() {
        UUID a = UUID.randomUUID();
        var res = PosLedgerReconRules.build(List.of(sale(a, "CASH", 1, "10.00")),
                Map.of(a, new Shift(a, "S1", "CLOSED", "POSTED", null, "JE-0042")));
        assertThat(res.shifts()).singleElement().satisfies(l -> {
            assertThat(l.confirmedEntry()).isEqualTo("JE-0042");
            assertThat(l.bucket()).isEqualTo(Bucket.POSTED);
        });
    }

    @Test void eachShiftListsItsTakingsByPaymentMethod() {
        UUID a = UUID.randomUUID();
        var res = PosLedgerReconRules.build(List.of(sale(a, "CASH", 2, "100.00"), sale(a, "CARD", 1, "50.00"), refund(a, "CARD", 1, "10.00")),
                Map.of(a, new Shift(a, "S1", "CLOSED", "POSTED", null)));
        var t = res.shifts().get(0).tenders();
        assertThat(t).extracting(PosLedgerReconRules.ShiftTender::tender).containsExactly("CARD", "CASH");
        assertThat(t.get(0).net()).isEqualByComparingTo("40.00");
        assertThat(t.get(0).refundsTotal()).isEqualByComparingTo("10.00");
        assertThat(t.get(1).net()).isEqualByComparingTo("100.00");
        assertThat(t.stream().map(PosLedgerReconRules.ShiftTender::net).reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add))
                .isEqualByComparingTo(res.shifts().get(0).net());
    }

    @Test void aSaleOnAccountIsItsOwnLineNotMixedIntoNotInAnyShift() {
        var res = PosLedgerReconRules.build(List.of(sale(null, "ACCOUNT", 2, "230.00"), sale(null, "CASH", 1, "10.00")), Map.of());
        assertThat(res.buckets()).extracting(PosLedgerReconRules.BucketLine::bucket)
                .containsExactly(Bucket.ACCOUNT_SALES, Bucket.NO_SHIFT);
        assertThat(res.notInLedgerNet()).isEqualByComparingTo("240.00");   // both still count as not in the ledger
        assertThat(Bucket.ACCOUNT_SALES.notInLedger()).isTrue();
    }

    @Test void aRefundWithNoShiftStaysNotInAnyShiftEvenIfItsMethodIsAccount() {
        var res = PosLedgerReconRules.build(List.of(refund(null, "ACCOUNT", 1, "10.00")), Map.of());
        assertThat(res.buckets()).extracting(PosLedgerReconRules.BucketLine::bucket).containsExactly(Bucket.NO_SHIFT);
    }
}
