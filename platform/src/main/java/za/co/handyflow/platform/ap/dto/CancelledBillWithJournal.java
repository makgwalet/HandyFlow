package za.co.handyflow.platform.ap.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * A cancelled bill whose approval still counts in the ledger, with the journal that would correct it. Nothing is posted.
 *
 * @param waitingReversal  number of a reversal that somebody drafted and nobody posted yet; null when there is none
 * @param vatDeclared      the input VAT is in a VAT period that is closed, so the correction needs a decision first
 * @param correction       the original lines with debit and credit swapped
 */
public record CancelledBillWithJournal(UUID billId, String billNumber, String supplierName, LocalDate billDate, BigDecimal totalAmount, BigDecimal vatAmount, UUID journalId,
                                       String journalNumber, LocalDate journalDate, String waitingReversal, boolean vatDeclared, LocalDate correctionDate, List<Line> correction) {
    public record Line(String accountCode, String accountName, BigDecimal debit, BigDecimal credit) {}
}
