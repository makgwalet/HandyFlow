package za.co.handyflow.platform.pos.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * OD-16 step 1: a read-only look at which POS takings reached the ledger. Nothing here posts or changes anything.
 * Money is grouped by the shift each sale belongs to, because POS posts one journal per closed shift.
 */
public record LedgerReconResponse(
        LocalDate from, LocalDate to, String timeZone,
        List<Bucket> buckets, List<Tender> tenders, List<Shift> shifts, boolean shiftsCapped,
        BigDecimal notInLedgerNet, int shiftsDiffering, int driftChecked, List<String> notes) {

    public record Bucket(String code, String label, String explanation, boolean notInLedger, int shifts,
                         long salesCount, BigDecimal salesTotal, long refundsCount, BigDecimal refundsTotal, BigDecimal net) {}

    public record Tender(String bucket, String tender, BigDecimal salesTotal, BigDecimal refundsTotal, BigDecimal net) {}

    /**
     * {@code confirmedEntry} is the journal number Accounting reports for the shift (null when none or not asked).
     * {@code postedTotal} is what the journal holds and {@code currentTotal} what the shift would post now; {@code differs} is
     * true when they are not the same, and null when either is unknown.
     */
    public record Shift(UUID id, String number, String bucket, String postingKey, String journalError, String confirmedEntry,
                        BigDecimal postedTotal, BigDecimal currentTotal, Boolean differs,
                        long salesCount, BigDecimal salesTotal, long refundsCount, BigDecimal refundsTotal, BigDecimal net,
                        List<ShiftTender> tenders) {}

    /** The shift's takings by payment method as POS recorded them. This is POS's side only; POS cannot see card or bank settlements. */
    public record ShiftTender(String tender, long salesCount, BigDecimal salesTotal, long refundsCount, BigDecimal refundsTotal, BigDecimal net) {}
}
