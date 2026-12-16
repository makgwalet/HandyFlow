package za.co.handyflow.platform.pos.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * One cash session laid out so it can be checked against the till count, the card and EFT statements and the ledger (phase 2F).
 * Read-only. "Findings" say what differs in plain words; they do not say why.
 */
public record ReconciliationResponse(
        UUID sessionId, String sessionNumber, String status, String tillName,
        Instant openedAt, Instant closedAt,
        // Cash
        BigDecimal openingFloat, BigDecimal expectedCash, BigDecimal countedCash, BigDecimal cashVariance,
        BigDecimal expectedCashNow, boolean changedSinceClose,
        // Sales
        BigDecimal salesTotal, BigDecimal refundsTotal, BigDecimal netTotal,
        // By tender, from payment records (empty when the business does not keep them)
        boolean paymentRecordsKept, List<Tender> tenders, long salesWithoutRecords, long salesNotMatchingRecords,
        // Ledger
        String journalStatus, String journalError,
        List<String> findings) {

    public record Tender(String method, long salesCount, BigDecimal paidIn, long refundCount, BigDecimal paidBack, BigDecimal net) {}
}
