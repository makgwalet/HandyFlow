package za.co.handyflow.platform.pos.domain.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import za.co.handyflow.platform.pos.domain.model.PosTransaction;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PosTransactionRepository extends JpaRepository<PosTransaction, UUID> {

    @Query("""
        SELECT t FROM PosTransaction t
        WHERE t.tenantId = :tenantId
        AND t.status != 'VOIDED'
        ORDER BY t.createdAt DESC
        """)
    Page<PosTransaction> findAll(TenantId tenantId, Pageable pageable);

    Optional<PosTransaction> findByIdAndTenantId(UUID id, TenantId tenantId);

    /** POS-1 (B7): the same, holding a write lock until the transaction ends. Used by refund, exchange and void. */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM PosTransaction t WHERE t.id = :id AND t.tenantId = :tenantId")
    Optional<PosTransaction> findByIdAndTenantIdForUpdate(@org.springframework.data.repository.query.Param("id") UUID id, @org.springframework.data.repository.query.Param("tenantId") TenantId tenantId);

    /** O1: the sale a till already sent under this id, if any. */
    @Query("SELECT t FROM PosTransaction t WHERE t.tenantId = :tenantId AND t.clientTransactionId = :key")
    Optional<PosTransaction> findByClientTransactionId(TenantId tenantId, String key);

    /** G14: completed refunds given as store credit, with a customer, not part of an exchange, that no card has been made for yet. Oldest first. */
    @Query("""
        SELECT t FROM PosTransaction t
        WHERE t.tenantId = :tenantId
        AND t.originalTransactionId IS NOT NULL
        AND t.exchangeId IS NULL
        AND t.status = 'COMPLETED'
        AND t.paymentMethod = 'STORE_CREDIT'
        AND t.customerId IS NOT NULL
        AND t.totalAmount > 0
        AND NOT EXISTS (SELECT 1 FROM PosCard c WHERE c.tenantId = t.tenantId AND c.sourceRefundId = t.id)
        ORDER BY t.createdAt ASC
        """)
    List<PosTransaction> findStoreCreditsWaiting(TenantId tenantId, Pageable pageable);

    // ── A3: invoicing a sale on account. Guarded updates, so one caller wins the claim and a made invoice is never replaced. ──

    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE PosTransaction t SET t.invoiceState = 'CLAIMED', t.invoiceClaimedAt = :now, t.invoiceError = NULL "
         + "WHERE t.tenantId = :tenantId AND t.id = :id AND t.status = 'COMPLETED' AND t.originalTransactionId IS NULL AND t.paymentMethod = 'ACCOUNT' AND t.invoiceId IS NULL "
         + "AND (t.invoiceState IS NULL OR t.invoiceState IN ('NONE','FAILED') OR (t.invoiceState = 'CLAIMED' AND t.invoiceClaimedAt < :stale))")
    int claimForInvoicing(TenantId tenantId, UUID id, Instant now, Instant stale);

    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE PosTransaction t SET t.invoiceState = 'CREATED', t.invoiceId = :invoiceId, t.invoiceNumber = :number, t.invoiceError = :note WHERE t.tenantId = :tenantId AND t.id = :id")
    int markInvoiced(TenantId tenantId, UUID id, UUID invoiceId, String number, String note);

    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE PosTransaction t SET t.invoiceState = 'FAILED', t.invoiceError = :message WHERE t.tenantId = :tenantId AND t.id = :id AND t.invoiceState = 'CLAIMED'")
    int markInvoiceFailed(TenantId tenantId, UUID id, String message);

    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE PosTransaction t SET t.invoiceState = 'NOT_LINKED', t.invoiceId = :invoiceId, t.invoiceNumber = :number, t.invoiceError = :message WHERE t.tenantId = :tenantId AND t.id = :id")
    int markInvoiceNotLinked(TenantId tenantId, UUID id, UUID invoiceId, String number, String message);

    /** Completed sales on account with no invoice made yet (or one that needs a person to look), newest first. */
    @Query("SELECT t FROM PosTransaction t WHERE t.tenantId = :tenantId AND t.status = 'COMPLETED' AND t.originalTransactionId IS NULL AND t.paymentMethod = 'ACCOUNT' "
         + "AND (t.invoiceState IS NULL OR t.invoiceState <> 'CREATED') ORDER BY t.createdAt DESC")
    List<PosTransaction> findAccountSalesNeedingInvoice(TenantId tenantId, Pageable pageable);

    @Query("""
        SELECT COALESCE(MAX(CAST(SUBSTRING(t.transactionNumber, 5) AS int)), 0)
        FROM PosTransaction t WHERE t.tenantId = :tenantId
        """)
    int findMaxTransactionSequence(TenantId tenantId);

    // ── Financial aggregates ──────────────────────────────────────────────────

    @Query("""
        SELECT COALESCE(SUM(t.totalAmount), 0) FROM PosTransaction t
        WHERE t.tenantId = :tenantId
        AND t.status = 'COMPLETED'
        AND t.originalTransactionId IS NULL
        AND t.createdAt BETWEEN :from AND :to
        """)
    BigDecimal sumSalesBetween(TenantId tenantId, Instant from, Instant to);

    @Query("""
        SELECT COUNT(t) FROM PosTransaction t
        WHERE t.tenantId = :tenantId
        AND t.status = 'COMPLETED'
        AND t.originalTransactionId IS NULL
        AND t.createdAt BETWEEN :from AND :to
        """)
    long countSalesBetween(TenantId tenantId, Instant from, Instant to);

    // NEW (HandyFlow BOS Discovery doc, Section 60/66): backs the fix for
    // getZReport()'s hardcoded totalVat/totalDiscount zeros. Same filter
    // shape as sumSalesBetween/countSalesBetween above — real sales only,
    // not refunds. PosTransaction.vatAmount/discountAmount are inferred
    // field names from PosService's txn.setTotals(subtotal, totalVat,
    // totalDiscount, totalAmount) call and ReceiptResponse's use of
    // txn.getVatAmount()/txn.getDiscountAmount() — not confirmed against
    // the PosTransaction entity class itself, which wasn't available.
    // Verify these two field names against the real entity before
    // trusting this query compiles as-is.
    @Query("""
        SELECT COALESCE(SUM(t.vatAmount), 0), COALESCE(SUM(t.discountAmount), 0)
        FROM PosTransaction t
        WHERE t.tenantId = :tenantId
        AND t.status = 'COMPLETED'
        AND t.originalTransactionId IS NULL
        AND t.createdAt BETWEEN :from AND :to
        """)
    Object[] sumVatAndDiscountBetween(TenantId tenantId, Instant from, Instant to);

    // ── Cash session queries ──────────────────────────────────────────────────

    /** All COMPLETED sales (not refunds) in a session — for expected-cash calculation */
    @Query("""
        SELECT COALESCE(SUM(t.totalAmount), 0) FROM PosTransaction t
        WHERE t.cashSessionId = :sessionId
        AND t.status = 'COMPLETED'
        AND t.paymentMethod = 'CASH'
        AND t.originalTransactionId IS NULL
        """)
    BigDecimal sumCashSalesBySession(UUID sessionId);

    /** Phase 1A-5: cash taken on CASH sales, including sales since refunded (the refund is deducted separately). */
    @Query("""
        SELECT COALESCE(SUM(t.totalAmount), 0) FROM PosTransaction t
        WHERE t.cashSessionId = :sessionId
        AND t.status IN ('COMPLETED', 'REFUNDED')
        AND t.paymentMethod = 'CASH'
        AND t.originalTransactionId IS NULL
        """)
    BigDecimal sumCashSalesInclRefundedBySession(UUID sessionId);

    /** Phase 1A-5: SPLIT sales in a session; the service reads the cash leg from each. */
    @Query("""
        SELECT t FROM PosTransaction t
        WHERE t.cashSessionId = :sessionId
        AND t.status IN ('COMPLETED', 'REFUNDED')
        AND t.paymentMethod = 'SPLIT'
        AND t.originalTransactionId IS NULL
        """)
    List<PosTransaction> findSplitSalesBySession(UUID sessionId);

    /** Phase 1A-5: cash paid out of the drawer in refunds attached to the session. */
    @Query("""
        SELECT COALESCE(SUM(t.totalAmount), 0) FROM PosTransaction t
        WHERE t.cashSessionId = :sessionId
        AND t.status = 'COMPLETED'
        AND t.paymentMethod = 'CASH'
        AND t.originalTransactionId IS NOT NULL
        """)
    BigDecimal sumCashRefundsBySession(UUID sessionId);

    @Query("""
        SELECT COALESCE(SUM(t.totalAmount), 0) FROM PosTransaction t
        WHERE t.cashSessionId = :sessionId
        AND t.status = 'COMPLETED'
        AND t.originalTransactionId IS NULL
        """)
    BigDecimal sumTotalSalesBySession(UUID sessionId);

    /**
     * FIX: backlog 1.6 — backs the batched GL posting at session close.
     * Same "real sales only" filter as every other session-scoped query
     * above (originalTransactionId IS NULL) — refunds are deliberately
     * excluded here too, matching this whole first pass's scope (sales
     * posting only; refund netting into the same batched entry is a
     * flagged, explicit follow-up, not silently included or dropped).
     */
    /** Phase 1A-10: sales in the session including those since refunded (the refunds are taken off separately). */
    @Query("""
        SELECT COALESCE(SUM(t.totalAmount), 0) FROM PosTransaction t
        WHERE t.cashSessionId = :sessionId
        AND t.status IN ('COMPLETED', 'REFUNDED')
        AND t.originalTransactionId IS NULL
        """)
    BigDecimal sumTotalSalesInclRefundedBySession(UUID sessionId);

    @Query("""
        SELECT COALESCE(SUM(t.vatAmount), 0) FROM PosTransaction t
        WHERE t.cashSessionId = :sessionId
        AND t.status IN ('COMPLETED', 'REFUNDED')
        AND t.originalTransactionId IS NULL
        """)
    BigDecimal sumVatInclRefundedBySession(UUID sessionId);

    /** Refund rows attached to the session, any method. */
    @Query("""
        SELECT COALESCE(SUM(t.totalAmount), 0) FROM PosTransaction t
        WHERE t.cashSessionId = :sessionId
        AND t.status = 'COMPLETED'
        AND t.originalTransactionId IS NOT NULL
        """)
    BigDecimal sumRefundTotalBySession(UUID sessionId);

    @Query("""
        SELECT COALESCE(SUM(t.vatAmount), 0) FROM PosTransaction t
        WHERE t.cashSessionId = :sessionId
        AND t.status = 'COMPLETED'
        AND t.originalTransactionId IS NOT NULL
        """)
    BigDecimal sumRefundVatBySession(UUID sessionId);

    @Query("""
        SELECT COALESCE(SUM(t.vatAmount), 0) FROM PosTransaction t
        WHERE t.cashSessionId = :sessionId
        AND t.status = 'COMPLETED'
        AND t.originalTransactionId IS NULL
        """)
    BigDecimal sumVatBySession(UUID sessionId);


    @Query("""
        SELECT COUNT(t) FROM PosTransaction t
        WHERE t.cashSessionId = :sessionId
        AND t.status = 'COMPLETED'
        AND t.originalTransactionId IS NULL
        """)
    int countBySession(UUID sessionId);

    // ── Refund queries ─────────────────────────────────────────────────────────

    /** Returns all REFUND transactions against an original sale */
    List<PosTransaction> findByOriginalTransactionIdAndTenantId(UUID originalTransactionId,
                                                                TenantId tenantId);

    // NEW (HandyFlow BOS Discovery doc, Section 60/66): backs the fix for
    // getZReport()'s hardcoded totalRefunds/refundCount zeros. Deliberately
    // the INVERSE filter of every "real sales" query above
    // (originalTransactionId IS NOT NULL = this IS a refund, per
    // PosTransaction.createRefund()'s own field-setting behavior).
    @Query("""
        SELECT COUNT(t), COALESCE(SUM(t.totalAmount), 0)
        FROM PosTransaction t
        WHERE t.tenantId = :tenantId
        AND t.status = 'COMPLETED'
        AND t.originalTransactionId IS NOT NULL
        AND t.createdAt BETWEEN :from AND :to
        """)
    Object[] sumRefundsBetween(TenantId tenantId, Instant from, Instant to);

    // ── Z-Report payment method breakdown ────────────────────────────────────

    @Query("""
        SELECT t.paymentMethod, COUNT(t), COALESCE(SUM(t.totalAmount), 0)
        FROM PosTransaction t
        WHERE t.tenantId = :tenantId
        AND t.status = 'COMPLETED'
        AND t.originalTransactionId IS NULL
        AND t.createdAt BETWEEN :from AND :to
        GROUP BY t.paymentMethod
        """)
    List<Object[]> sumByPaymentMethodBetween(TenantId tenantId, Instant from, Instant to);

    // ── Z-report of one session (phase 1B-2d): the same figures as the time-range queries above, but only for
    //    the sales and refunds attached to the session. Used for till sessions, where the time range would also
    //    pick up the other tills' sales. ─────────────────────────────────────────────────────────────────────────

    @Query("""
        SELECT COALESCE(SUM(t.vatAmount), 0), COALESCE(SUM(t.discountAmount), 0)
        FROM PosTransaction t
        WHERE t.cashSessionId = :sessionId
        AND t.status = 'COMPLETED'
        AND t.originalTransactionId IS NULL
        """)
    Object[] sumVatAndDiscountBySession(UUID sessionId);

    @Query("""
        SELECT COUNT(t) FROM PosTransaction t
        WHERE t.cashSessionId = :sessionId
        AND t.status = 'COMPLETED'
        AND t.originalTransactionId IS NOT NULL
        """)
    long countRefundsBySession(UUID sessionId);

    @Query("""
        SELECT t.paymentMethod, COUNT(t), COALESCE(SUM(t.totalAmount), 0)
        FROM PosTransaction t
        WHERE t.cashSessionId = :sessionId
        AND t.status = 'COMPLETED'
        AND t.originalTransactionId IS NULL
        GROUP BY t.paymentMethod
        """)
    List<Object[]> sumByPaymentMethodBySession(UUID sessionId);

    @Query("""
        SELECT ti.itemName,
               COALESCE(SUM(ti.qty), 0),
               COALESCE(SUM(ti.lineTotal), 0)
        FROM PosTransactionItem ti
        JOIN PosTransaction t ON ti.transactionId = t.id
        WHERE t.cashSessionId = :sessionId
        AND t.status = 'COMPLETED'
        AND t.originalTransactionId IS NULL
        GROUP BY ti.itemName
        ORDER BY SUM(ti.lineTotal) DESC
        """)
    List<Object[]> topItemsBySession(UUID sessionId, Pageable pageable);

    /** Catalogue items sold in a period (S1): item, quantity sold less nothing, and last sale. Sales only, voids left out. */
    @Query("""
        SELECT ti.catalogueItemId, COALESCE(SUM(ti.qty), 0), MAX(t.createdAt)
        FROM PosTransactionItem ti
        JOIN PosTransaction t ON ti.transactionId = t.id
        WHERE t.tenantId = :tenantId AND ti.catalogueItemId IS NOT NULL
        AND t.status IN ('COMPLETED', 'REFUNDED') AND t.originalTransactionId IS NULL
        AND t.createdAt >= :from AND t.createdAt < :to
        GROUP BY ti.catalogueItemId
        ORDER BY SUM(ti.qty) DESC
        """)
    List<Object[]> catalogueItemsSold(TenantId tenantId, Instant from, Instant to, Pageable pageable);

    // ── Top items (for Z-report) ──────────────────────────────────────────────

    @Query("""
        SELECT ti.itemName,
               COALESCE(SUM(ti.qty), 0),
               COALESCE(SUM(ti.lineTotal), 0)
        FROM PosTransactionItem ti
        JOIN PosTransaction t ON ti.transactionId = t.id
        WHERE t.tenantId = :tenantId
        AND t.status = 'COMPLETED'
        AND t.originalTransactionId IS NULL
        AND t.createdAt BETWEEN :from AND :to
        GROUP BY ti.itemName
        ORDER BY SUM(ti.lineTotal) DESC
        """)
    List<Object[]> topItemsBetween(TenantId tenantId, Instant from, Instant to, Pageable pageable);

    // ── Sales by till / cashier (phase 2A). Sales = real sales still standing or since refunded; refunds = refund rows. Voids are left out. ──

    @Query("""
        SELECT s.tillId, COUNT(t), COALESCE(SUM(t.totalAmount), 0), COALESCE(SUM(t.vatAmount), 0)
        FROM PosTransaction t LEFT JOIN PosCashSession s ON s.id = t.cashSessionId AND s.tenantId = t.tenantId
        WHERE t.tenantId = :tenantId AND t.createdAt >= :from AND t.createdAt < :to
        AND t.status IN ('COMPLETED', 'REFUNDED') AND t.originalTransactionId IS NULL
        GROUP BY s.tillId
        """)
    List<Object[]> salesByTill(TenantId tenantId, Instant from, Instant to);

    @Query("""
        SELECT s.tillId, COUNT(t), COALESCE(SUM(t.totalAmount), 0), COALESCE(SUM(t.vatAmount), 0)
        FROM PosTransaction t LEFT JOIN PosCashSession s ON s.id = t.cashSessionId AND s.tenantId = t.tenantId
        WHERE t.tenantId = :tenantId AND t.createdAt >= :from AND t.createdAt < :to
        AND t.status = 'COMPLETED' AND t.originalTransactionId IS NOT NULL
        GROUP BY s.tillId
        """)
    List<Object[]> refundsByTill(TenantId tenantId, Instant from, Instant to);

    /** Ledger reconciliation (OD-16 step 1): sales by shift and payment method. Voids are left out. */
    @Query("""
        SELECT t.cashSessionId, t.paymentMethod, COUNT(t), COALESCE(SUM(t.totalAmount), 0), COALESCE(SUM(t.vatAmount), 0)
        FROM PosTransaction t
        WHERE t.tenantId = :tenantId AND t.createdAt >= :from AND t.createdAt < :to
        AND t.status IN ('COMPLETED', 'REFUNDED') AND t.originalTransactionId IS NULL
        GROUP BY t.cashSessionId, t.paymentMethod
        """)
    List<Object[]> reconSales(TenantId tenantId, Instant from, Instant to);

    @Query("""
        SELECT t.cashSessionId, t.paymentMethod, COUNT(t), COALESCE(SUM(t.totalAmount), 0), COALESCE(SUM(t.vatAmount), 0)
        FROM PosTransaction t
        WHERE t.tenantId = :tenantId AND t.createdAt >= :from AND t.createdAt < :to
        AND t.status = 'COMPLETED' AND t.originalTransactionId IS NOT NULL
        GROUP BY t.cashSessionId, t.paymentMethod
        """)
    List<Object[]> reconRefunds(TenantId tenantId, Instant from, Instant to);

    /** T6: what the sales and the refunds in a period came to on the transaction itself (VAT, total), to compare with the lines. */
    @Query("""
        SELECT COALESCE(SUM(t.vatAmount), 0), COALESCE(SUM(t.totalAmount), 0)
        FROM PosTransaction t
        WHERE t.tenantId = :tenantId AND t.createdAt >= :from AND t.createdAt < :to
        AND t.status IN ('COMPLETED', 'REFUNDED') AND t.originalTransactionId IS NULL
        """)
    List<Object[]> taxTxnSales(TenantId tenantId, Instant from, Instant to);

    @Query("""
        SELECT COALESCE(SUM(t.vatAmount), 0), COALESCE(SUM(t.totalAmount), 0)
        FROM PosTransaction t
        WHERE t.tenantId = :tenantId AND t.createdAt >= :from AND t.createdAt < :to
        AND t.status = 'COMPLETED' AND t.originalTransactionId IS NOT NULL
        """)
    List<Object[]> taxTxnRefunds(TenantId tenantId, Instant from, Instant to);

    /** A customer's sales and refunds (voids left out), newest first. Sales have no original transaction; refunds do. */
    @Query("""
        SELECT t FROM PosTransaction t
        WHERE t.tenantId = :tenantId AND t.customerId = :customerId AND t.status IN ('COMPLETED', 'REFUNDED')
        ORDER BY t.createdAt DESC
        """)
    Page<PosTransaction> customerHistory(TenantId tenantId, UUID customerId, Pageable pageable);

    /** Count, total and latest date of a customer's sales (no original transaction) or of their refunds. */
    @Query("""
        SELECT COUNT(t), COALESCE(SUM(t.totalAmount), 0), MAX(t.createdAt)
        FROM PosTransaction t
        WHERE t.tenantId = :tenantId AND t.customerId = :customerId
        AND t.status IN ('COMPLETED', 'REFUNDED') AND t.originalTransactionId IS NULL
        """)
    List<Object[]> customerSalesTotals(TenantId tenantId, UUID customerId);

    @Query("""
        SELECT COUNT(t), COALESCE(SUM(t.totalAmount), 0), MAX(t.createdAt)
        FROM PosTransaction t
        WHERE t.tenantId = :tenantId AND t.customerId = :customerId
        AND t.status = 'COMPLETED' AND t.originalTransactionId IS NOT NULL
        """)
    List<Object[]> customerRefundTotals(TenantId tenantId, UUID customerId);

    @Query("""
        SELECT t.servedBy, t.servedByName, COUNT(t), COALESCE(SUM(t.totalAmount), 0), COALESCE(SUM(t.vatAmount), 0)
        FROM PosTransaction t
        WHERE t.tenantId = :tenantId AND t.createdAt >= :from AND t.createdAt < :to
        AND t.status IN ('COMPLETED', 'REFUNDED') AND t.originalTransactionId IS NULL
        GROUP BY t.servedBy, t.servedByName
        """)
    List<Object[]> salesByCashier(TenantId tenantId, Instant from, Instant to);

    @Query("""
        SELECT t.servedBy, t.servedByName, COUNT(t), COALESCE(SUM(t.totalAmount), 0), COALESCE(SUM(t.vatAmount), 0)
        FROM PosTransaction t
        WHERE t.tenantId = :tenantId AND t.createdAt >= :from AND t.createdAt < :to
        AND t.status = 'COMPLETED' AND t.originalTransactionId IS NOT NULL
        GROUP BY t.servedBy, t.servedByName
        """)
    List<Object[]> refundsByCashier(TenantId tenantId, Instant from, Instant to);

    // ── Reconciliation checks (phase 2F): a sale with no payment record, and a sale whose records do not add up ──

    @Query("""
        SELECT COUNT(t) FROM PosTransaction t
        WHERE t.cashSessionId = :sessionId AND t.originalTransactionId IS NULL AND t.status IN ('COMPLETED', 'REFUNDED')
        AND NOT EXISTS (SELECT 1 FROM PosPayment p WHERE p.transactionId = t.id AND p.direction = 'SALE')
        """)
    long countSalesWithoutPaymentRecords(UUID sessionId);

    @Query("""
        SELECT COUNT(t) FROM PosTransaction t
        WHERE t.cashSessionId = :sessionId AND t.originalTransactionId IS NULL AND t.status IN ('COMPLETED', 'REFUNDED')
        AND EXISTS (SELECT 1 FROM PosPayment p WHERE p.transactionId = t.id AND p.direction = 'SALE')
        AND t.totalAmount <> (SELECT COALESCE(SUM(p2.amount), 0) FROM PosPayment p2
                              WHERE p2.transactionId = t.id AND p2.direction = 'SALE' AND p2.status = 'CONFIRMED')
        """)
    long countSalesNotMatchingPaymentRecords(UUID sessionId);
}
