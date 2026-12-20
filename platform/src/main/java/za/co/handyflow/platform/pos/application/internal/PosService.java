package za.co.handyflow.platform.pos.application.internal;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.catalogue.CatalogueFacade;
import za.co.handyflow.platform.catalogue.CatalogueItemSummary;
import za.co.handyflow.platform.pos.domain.model.*;
import za.co.handyflow.platform.pos.domain.repository.*;
import za.co.handyflow.platform.pos.dto.*;
import za.co.handyflow.platform.shared.BusinessException;
import za.co.handyflow.platform.shared.NotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.notifications.application.NotificationRequest;
import za.co.handyflow.platform.notifications.application.Recipient;
import za.co.handyflow.platform.notifications.application.TenantAdminRecipients;
import za.co.handyflow.platform.notifications.application.internal.NotificationService;
import za.co.handyflow.platform.notifications.domain.model.NotificationType;
import za.co.handyflow.platform.notifications.domain.model.NotificationSeverity;
import za.co.handyflow.platform.accounting.application.AccountingFacade;
import za.co.handyflow.platform.accounting.application.PostingKeys;
import za.co.handyflow.platform.accounting.dto.CreateJournalEntryRequest;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class PosService {

    private static final BigDecimal VAT_DIVISOR       = BigDecimal.valueOf(100);
    private static final ZoneId     ZONE_SA           = ZoneId.of("Africa/Johannesburg");

    // FIX: backlog 1.6/10.1 — account codes for the batched session-close
    // posting. Real, confirmed seeded codes from ChartOfAccountsSeeder,
    // not invented. See postSessionSalesJournal()'s own Javadoc for the
    // full rationale (single clearing account, not per-payment-method
    // splitting; sales only, refunds excluded from this pass).

    private final PosTransactionRepository       transactionRepo;
    private final PosTransactionItemRepository   transactionItemRepo;
    private final PosStockItemRepository         stockItemRepo;
    private final PosStockMovementRepository     movementRepo;
    private final PosPurchaseOrderRepository     purchaseOrderRepo;
    private final PosPurchaseOrderItemRepository purchaseOrderItemRepo;
    private final PosCashSessionRepository       cashSessionRepo;
    private final PosTillRepository              tillRepo;
    private final PosPaymentRepository           paymentRepo;
    private final PosCashMovementRepository      cashMovementRepo;
    private final PosStockAdjustmentRepository   adjustmentRepo;
    private final PosStockAdjustmentItemRepository adjustmentItemRepo;
    private final CatalogueFacade catalogueFacade;
    private final ObjectMapper                   objectMapper;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final NotificationService notificationService;
    private final TenantAdminRecipients tenantAdminRecipients;
    private final PosSettingsService posSettingsService;
    private final PosNumberAllocator numberAllocator;

    // Phase 1B-1a: sale, refund and void stock goes through this port. Built on first use from the two
    // repositories so the constructor (and the tests that build the service from mocks) stay as they were.
    // A later patch replaces this with an injected router that picks the implementation per tenant.
    private volatile PosStockPort legacyStock;
    private volatile PosStockPort supplyChainStock;

    /** Present in the running application; null only where a test builds the service by hand (then POS stock is used). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.supplychain.application.StockFacade stockFacade;

    /** True once the tenant has been moved to Supply Chain stock (setting stock_source). */
    private boolean onSupplyChain(TenantId tenantId) {
        return stockFacade != null && "SUPPLYCHAIN".equals(posSettingsService.stockSource(tenantId));
    }

    /** POS's own stock screens, adjustments and purchase orders are retired for a switched tenant. */
    private void requirePosStock(TenantId tenantId) {
        if (onSupplyChain(tenantId)) {
            throw new BusinessException("Stock for this business is kept in Supply Chain. "
                    + "Use Supply Chain (goods receipts, stock counts) to add or change stock.");
        }
    }

    private List<za.co.handyflow.platform.supplychain.application.StockFacade.StockRow> supplyChainRows(TenantId tenantId) {
        return stockFacade.existingStoreLocation(tenantId)
                .map(loc -> stockFacade.stockAt(tenantId, loc)).orElse(List.of());
    }

    private StockItemResponse mapSupplyChainRow(TenantId tenantId,
                                                za.co.handyflow.platform.supplychain.application.StockFacade.StockRow r) {
        CatalogueItemSummary c = catalogueFacade.findItemById(tenantId, r.catalogueItemId()).orElse(null);
        return new StockItemResponse(r.inventoryId(), r.catalogueItemId(),
                c == null ? "Unknown" : c.name(), c == null ? null : c.sku(), c == null ? null : c.barcode(),
                r.onHand(), BigDecimal.ZERO, r.onHand(), r.reorderPoint(), r.reorderQty(),
                r.avgCost(), c == null || c.defaultPrice() == null ? BigDecimal.ZERO : c.defaultPrice(),
                r.binLocation(), r.isLow(), r.updatedAt());
    }

    /** Which stock the tenant sells from: Supply Chain once switched (setting stock_source), otherwise POS's own. */
    private PosStockPort stock(TenantId tenantId) {
        if (onSupplyChain(tenantId)) {
            PosStockPort p = supplyChainStock;
            if (p == null) {
                p = new SupplyChainStock(stockFacade, catalogueFacade, posSettingsService::allowNegativeStock);
                supplyChainStock = p;
            }
            return p;
        }
        PosStockPort p = legacyStock;
        if (p == null) {
            p = new LegacyPosStock(stockItemRepo, movementRepo, this::notifyLowStock);
            legacyStock = p;
        }
        return p;
    }
    private final za.co.handyflow.platform.audittrail.application.AuditTrailFacade trail;
    // FIX: backlog 1.6/10.1 — posts a single batched sales journal at
    // cash-session close, instead of nothing reaching the ledger at all.
    // Direct AccountingFacade call (not an event, unlike Invoicing) —
    // confirmed no circular dependency: accounting does not depend on
    // pos, so pos depending on accounting is a clean one-directional
    // edge, same shape as AP's own migration.
    private final AccountingFacade accountingFacade;
    // Module seam step 2 (audit F7): skip the ledger posting for a tenant without Accounting once handyflow.seams.skip
    // includes "accounting". Not final, so the generated constructor (and tests that call it) are unchanged.
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.billing.Seams seams;
    /** T1: the company VAT setting. Not final for the same reason as above; null in hand-built tests, which keep the item's own rate. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.invoicing.application.InvoicingFacade invoicingFacade;
    /** G4: gift card tender. Not final, and null in hand-built tests, where a sale without a card is unchanged. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private PosCardRedeemer cardRedeemer;
    /** POS-6: optional card/EFT/paid-out/drop account codes. Null in hand-built tests, where the shift journal is unchanged. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private PosLedgerCodesService ledgerCodes;
    /** POS-9c: promotions running today. Null in hand-built tests, where a sale has no promotion. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private PosPromotionService promotions;

    /** The promotions in force right now for this business; empty when there are none (or in tests). Never stops a sale. */
    private List<PosPromotionRules.Promo> runningPromotions(TenantId tenantId) {
        if (promotions == null) return List.of();
        try {
            return promotions.active(tenantId, LocalDate.now(ZONE_SA));
        } catch (RuntimeException e) {
            log.warn("[POS] Could not read promotions, selling without them: {}", e.getMessage());
            return List.of();
        }
    }

    // FIX (VAT consolidation pass): replaces the private static final
    // BigDecimal.valueOf(15) literal that used to sit above the field
    // list — see VatRateProvider's own Javadoc for the full "scattered
    // in 4+ places" finding this closes. ratePercent() (15.00) matches
    // this class's own existing percentage-based arithmetic exactly, so
    // every call site below only needed its literal swapped, not its
    // math rewritten.
    private final za.co.handyflow.platform.shared.VatRateProvider vatRateProvider;
    /** Phase 3 customer link. Null in hand-built tests; with none, a chosen customer id is stored as sent. */
    private final za.co.handyflow.platform.crm.CrmFacade crmFacade;

    // ═══════════════════════════════════════════════════════════════════════════
    // Summary
    // ═══════════════════════════════════════════════════════════════════════════

    @Transactional(readOnly = true)
    public PosSummaryResponse getSummary(TenantId tenantId) {
        ZonedDateTime startOfDay   = LocalDate.now(ZONE_SA).atStartOfDay(ZONE_SA);
        ZonedDateTime startOfMonth = LocalDate.now(ZONE_SA).withDayOfMonth(1).atStartOfDay(ZONE_SA);
        ZonedDateTime now          = ZonedDateTime.now(ZONE_SA);

        Instant dayFrom   = startOfDay.toInstant();
        Instant monthFrom = startOfMonth.toInstant();
        Instant to        = now.toInstant();

        BigDecimal salesToday      = transactionRepo.sumSalesBetween(tenantId, dayFrom, to);
        BigDecimal salesThisMonth  = transactionRepo.sumSalesBetween(tenantId, monthFrom, to);
        long txToday               = transactionRepo.countSalesBetween(tenantId, dayFrom, to);
        long txMonth               = transactionRepo.countSalesBetween(tenantId, monthFrom, to);
        // FIX: was stockItemRepo.count() — the raw, un-scoped JpaRepository
        // method, counting stock items across every tenant in the database.
        // Every other line in this method already correctly scopes by
        // tenantId; this one didn't, so "total stock items" on the dashboard
        // was showing the wrong number to every single tenant.
        long totalStockItems;
        long lowStockItems;
        long pendingOrders;
        if (onSupplyChain(tenantId)) {
            // Supply Chain holds the stock; POS purchase orders are retired.
            var rows = supplyChainRows(tenantId);
            totalStockItems = rows.size();
            lowStockItems   = rows.stream().filter(r -> r.isLow()).count();
            pendingOrders   = 0;
        } else {
            totalStockItems = stockItemRepo.countByTenantId(tenantId);
            lowStockItems   = stockItemRepo.countLowStock(tenantId);
            pendingOrders   = purchaseOrderRepo.findAll(tenantId, Pageable.unpaged())
                    .stream().filter(p -> "ORDERED".equals(p.getStatus()) || "PARTIALLY_RECEIVED".equals(p.getStatus()))
                    .count();
        }

        return new PosSummaryResponse(salesToday, salesThisMonth,
                txToday, txMonth, totalStockItems, lowStockItems, pendingOrders);
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // Cash Sessions
    // ═══════════════════════════════════════════════════════════════════════════

    @Transactional
    public CashSessionResponse openCashSession(TenantId tenantId, UUID userId,
                                               String userName, OpenCashSessionRequest req) {
        return openCashSession(tenantId, userId, userName, req, null);
    }

    /** With several tills on, the session belongs to {@code tillId}; otherwise the till is ignored (behaviour before 1B-2b). */
    @Transactional
    public CashSessionResponse openCashSession(TenantId tenantId, UUID userId,
                                               String userName, OpenCashSessionRequest req, UUID tillId) {
        boolean multi = posSettingsService.multiTill(tenantId);
        if (multi) {
            if (tillId == null) throw new BusinessException(CHOOSE_TILL);
            PosTill till = tillRepo.findByIdAndTenantId(tillId, tenantId)
                    .orElseThrow(() -> new BusinessException("Unknown till."));
            if (!till.isActive()) throw new BusinessException("This till has been retired.");
        }
        // Only one open session at a time (per till when several tills are on)
        resolveOpenSession(tenantId, tillId).ifPresent(existing -> {
            throw new BusinessException("A cash session is already open" + (multi ? " on this till" : "") + ": "
                    + existing.getSessionNumber() + ". Close it before opening a new one.");
        });

        int seq     = cashSessionRepo.findMaxSessionSequence(tenantId) + 1;
        String num  = "SES" + String.format("%05d", seq);

        PosCashSession session = PosCashSession.open(tenantId, num, userId, userName,
                req.openingFloat(), req.notes());
        if (multi) session.assignTill(tillId);
        try {
            // Flush now so the unique "one open session per tenant" index (V1317) is checked here,
            // where it can be reported clearly, rather than at commit (POS audit F-10).
            cashSessionRepo.saveAndFlush(session);
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            throw new BusinessException("A cash session is already open. Close it before opening a new one.");
        }
        audit(tenantId, "POS_SESSION_OPENED", "POS_CASH_SESSION", session.getId(), auditMap(
                "number", num, "openingFloat", req.openingFloat()));
        log.info("[POS] Cash session {} opened by {} with float {}", num, userName, req.openingFloat());
        return mapSession(session);
    }

    /** Existing entry point: the caller is treated as a manager, as before POS-1. The controller uses the overload below. */
    @Transactional
    public CashSessionResponse closeCashSession(TenantId tenantId, UUID sessionId,
                                                UUID userId, String userName,
                                                CloseCashSessionRequest req) {
        return closeCashSession(tenantId, sessionId, userId, userName, req, true);
    }

    /**
     * POS-1 (B13): the person who opened a shift closes it; a manager may close any. The session is locked while it closes, so a sale
     * cannot land in it after its totals were read.
     */
    @Transactional
    public CashSessionResponse closeCashSession(TenantId tenantId, UUID sessionId,
                                                UUID userId, String userName,
                                                CloseCashSessionRequest req, boolean manager) {
        PosCashSession session = cashSessionRepo.findByIdAndTenantIdForUpdate(sessionId, tenantId)
                .orElseThrow(() -> new NotFoundException("Cash session not found"));
        if (!PosTillRules.mayUseSession(session.getOpenedBy(), userId, manager)) {
            throw new BusinessException("This shift was opened by " + session.getOpenedByName() + ". Only they or a manager can close it.");
        }

        if (session.isClosed()) {
            throw new BusinessException("Session " + session.getSessionNumber() + " is already closed");
        }

        BigDecimal expectedCash    = expectedCashFor(tenantId, sessionId);
        BigDecimal totalSales      = transactionRepo.sumTotalSalesBySession(sessionId);
        int        txCount         = transactionRepo.countBySession(sessionId);

        session.close(userId, userName, req.closingFloat(), expectedCash,
                totalSales, txCount, req.notes());
        cashSessionRepo.save(session);
        audit(tenantId, "POS_SESSION_CLOSED", "POS_CASH_SESSION", session.getId(), auditMap(
                "number", session.getSessionNumber(), "expectedCash", expectedCash,
                "counted", req.closingFloat(), "variance", session.getCashVariance(),
                "salesTotal", totalSales, "sales", txCount));

        // FIX: backlog 1.6/10.1 — was previously nothing here; a whole
        // day's POS sales never reached the general ledger. Batched as
        // ONE journal entry per session close (not one per sale), per
        // your own confirmed decision on posting granularity. Sales
        // only — refunds are excluded from totalSales/vatTotal by the
        // same query filters every other session total already uses
        // (originalTransactionId IS NULL); refund netting into this
        // entry is a flagged follow-up, not silently included.
        // Debits a single "Cash and Cash Equivalents" (1010) clearing
        // account for the FULL total (cash+card+EFT combined) rather
        // than splitting per payment method — the actual bank deposit
        // (once card/EFT settlements land, cash is banked) is exactly
        // what Accounting's own existing bank-reconciliation feature
        // (reconcileTransaction/reconcileWithNewJournal) already exists
        // to match up later; this entry just correctly recognizes the
        // revenue and VAT liability at the moment of sale, which is the
        // actual gap backlog 1.6 identified.
        postSessionSalesJournal(tenantId, session);
        postCashMovesJournal(tenantId, session);

        // FIX: backlog 10.2 — was calling BOTH an old unconditional
        // notification (fired on ANY nonzero variance, from before the
        // tolerance system existed) AND evaluateCashVariance() (the
        // real, tolerance-aware implementation, correctly using
        // PosSettings' configurable percentage/amount floor and
        // CRITICAL-tier escalation). Running both meant: any variance
        // WITHIN tolerance still notified anyway (the tolerance
        // suppression never actually worked), and any variance OUTSIDE
        // tolerance notified TWICE. This was leftover code from before
        // the real fix landed, never deleted — not a design gap needing
        // a decision, just dead/duplicate code removal.
        evaluateCashVariance(tenantId, session, userName);

        log.info("[POS] Session {} closed. Variance: {}", session.getSessionNumber(), session.getCashVariance());
        return mapSession(session);
    }

    @Transactional(readOnly = true)
    public Optional<CashSessionResponse> getOpenSession(TenantId tenantId) {
        return getOpenSession(tenantId, null);
    }

    @Transactional(readOnly = true)
    public Optional<CashSessionResponse> getOpenSession(TenantId tenantId, UUID tillId) {
        return resolveOpenSession(tenantId, tillId).map(this::mapSession);
    }

    private static final String CHOOSE_TILL = "Choose which till you are working at.";

    /**
     * The one place that finds the open session for a sale, refund or lookup (phase 1B-2b). With several tills off this
     * is the tenant's single open session, exactly as before; with them on it is the open session on the till given.
     * Nothing else in this class may call {@code findOpenSession}; a test reads the source to make sure.
     */
    private Optional<PosCashSession> resolveOpenSession(TenantId tenantId, UUID tillId) {
        if (!posSettingsService.multiTill(tenantId)) return cashSessionRepo.findOpenSession(tenantId);
        if (tillId == null) return Optional.empty();
        return cashSessionRepo.findOpenSessionOnTill(tenantId, tillId);
    }

    private String noOpenSessionMessage(TenantId tenantId, UUID tillId) {
        if (tillId == null && posSettingsService.multiTill(tenantId)) return CHOOSE_TILL;
        return "No open cash session. Open a cash session before processing CASH sales.";
    }

    /** A till's session is used by the person who opened it, or by a manager. Does not apply without tills. */
    private void requireMayUse(PosCashSession session, UUID userId, boolean manager) {
        if (session.getTillId() != null && !PosTillRules.mayUseSession(session.getOpenedBy(), userId, manager)) {
            throw new BusinessException("This till's cash session was opened by " + session.getOpenedByName()
                    + ". Ask them or a manager to take the sale.");
        }
    }

    private String tillName(UUID tillId) {
        if (tillId == null || tillRepo == null) return null;
        return tillRepo.findById(tillId).map(PosTill::getName).orElse(null);
    }

    @Transactional(readOnly = true)
    public Page<CashSessionResponse> getSessions(TenantId tenantId, Pageable pageable) {
        return cashSessionRepo.findAll(tenantId, pageable).map(this::mapSession);
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // POS Terminal — Process Sale
    // ═══════════════════════════════════════════════════════════════════════════

    /** Existing entry point: the caller may override price control (behaviour before phase 1A-2). */
    @Transactional
    public TransactionResponse processSale(TenantId tenantId, UUID userId,
                                           String staffName, ProcessSaleRequest req) {
        return processSale(tenantId, userId, staffName, req, true);
    }

    @Transactional
    public TransactionResponse processSale(TenantId tenantId, UUID userId,
                                           String staffName, ProcessSaleRequest req,
                                           boolean canOverridePrice) {
        return processSale(tenantId, userId, staffName, req, canOverridePrice, null);
    }

    /** {@code tillId} matters only when the tenant has several tills on (phase 1B-2b). */
    @Transactional
    public TransactionResponse processSale(TenantId tenantId, UUID userId,
                                           String staffName, ProcessSaleRequest req,
                                           boolean canOverridePrice, UUID tillId) {
        return processSale(tenantId, userId, staffName, req, canOverridePrice, tillId, true);
    }

    /** {@code checkCustomer} is false only for an exchange, which keeps the original sale's customer even if CRM has since removed them. */
    TransactionResponse processSale(TenantId tenantId, UUID userId,
                                    String staffName, ProcessSaleRequest saleReq,
                                    boolean canOverridePrice, UUID tillId, boolean checkCustomer) {
        return processSale(tenantId, userId, staffName, saleReq, canOverridePrice, tillId, checkCustomer, null);
    }

    /**
     * O7: a sale that has already happened at an offline till. It goes through every ordinary check, but a stock shortage does not refuse it:
     * the short items are written to {@code shortagesOut} (same wording as the refusal) and stock goes below zero, to be put right by the person who controls stock.
     */
    @Transactional
    public TransactionResponse processOfflineSale(TenantId tenantId, UUID userId, String staffName, ProcessSaleRequest req,
                                                  UUID tillId, List<String> shortagesOut) {
        return processSale(tenantId, userId, staffName, req, false, tillId, true, shortagesOut == null ? new ArrayList<>() : shortagesOut);
    }

    /** {@code shortagesOut} is null for every ordinary sale: a shortage then refuses the sale, as it always has. */
    TransactionResponse processSale(TenantId tenantId, UUID userId,
                                    String staffName, ProcessSaleRequest saleReq,
                                    boolean canOverridePrice, UUID tillId, boolean checkCustomer, List<String> shortagesOut) {
        // ── O1: a sale the till has already sent under this id comes back as it was saved, and nothing new is made. This is checked before
        //    anything is touched (stock, gift cards, the shift), so a repeat can never take a second card payment or a second stock issue.
        final String clientTxnId = PosSaleRules.clientTransactionId(saleReq.clientTransactionId());
        if (clientTxnId != null) {
            String keyProblem = PosSaleRules.clientTransactionIdProblem(clientTxnId);
            if (keyProblem != null) throw new BusinessException(keyProblem);
            PosTransaction already = transactionRepo.findByClientTransactionId(tenantId, clientTxnId).orElse(null);
            if (already != null) return mapTransaction(already, transactionItemRepo.findByTransactionId(already.getId()));
        }
        // ── Gift card tender (G4): a sale with no card passes through unchanged. With one, the code is replaced by the masked card before anything is stored.
        PosCardRedeemer.Prepared cardTender = cardRedeemer == null || !PosCardTender.usesCard(saleReq)
                ? PosCardRedeemer.Prepared.none(saleReq) : cardRedeemer.prepare(tenantId, userId, saleReq, !checkCustomer);
        final ProcessSaleRequest req = cardTender.req();
        // ── Customer link (phase 3): a chosen customer must exist in this business's CRM ──
        String customerName = req.customerName();
        boolean customerBlocked = false;
        if (checkCustomer && req.customerId() != null && crmFacade != null) {
            var found = crmFacade.findCustomerById(tenantId, req.customerId())
                    .orElseThrow(() -> new BusinessException("That customer was not found. Choose again, or sell without a customer."));
            if (customerName == null || customerName.isBlank()) customerName = found.name();
            customerBlocked = found.isBlocked();
        }

        // ── Input checks (always on; reject only values that cannot be a real sale) ──
        PosSaleRules.validate(req);

        // ── POS-2: a new business confirms its setup checklist before its first sale. Existing businesses were confirmed by V1436.
        if (posSettingsService.setupPending(tenantId)) throw new BusinessException(PosSetupRules.SETUP_PENDING);

        // ── Account sale (A1): off unless the tenant turned it on. A sale on account needs a chosen customer who is not blocked.
        String accountProblem = PosSaleRules.accountProblem(req, posSettingsService.requireCustomerForAccount(tenantId), !checkCustomer, customerBlocked);
        if (accountProblem != null) throw new BusinessException(accountProblem);

        // ── Voucher tender (G0): off unless the tenant turned it on. An exchange (checkCustomer false) builds its own voucher leg.
        String voucherProblem = PosSaleRules.voucherProblem(saleReq, posSettingsService.restrictVoucherTender(tenantId), !checkCustomer);
        if (voucherProblem != null) throw new BusinessException(voucherProblem);

        // ── Price control (off unless the tenant turned it on; supervisors are exempt, and their overrides are recorded) ──
        List<String> overrides = List.of();
        PosSettingsService.PriceControl pc = posSettingsService.priceControl(tenantId);
        if (pc != null && pc.enforced()) {
            List<String> found = priceViolations(tenantId, req, pc.maxDiscountPct());
            if (!found.isEmpty()) {
                if (!canOverridePrice) throw new BusinessException(found.get(0));
                overrides = found;
            }
        }

        // ── Resolve cash session ───────────────────────────────────────────────
        UUID sessionId = null;
        boolean isCashInvolved = "CASH".equals(req.paymentMethod())
                || (req.splitPayments() != null && req.splitPayments().stream()
                .anyMatch(s -> "CASH".equals(s.paymentMethod())));

        if (isCashInvolved) {
            PosCashSession session = resolveOpenSession(tenantId, tillId)
                    .orElseThrow(() -> new BusinessException(noOpenSessionMessage(tenantId, tillId)));
            requireMayUse(session, userId, canOverridePrice);
            sessionId = session.getId();
        } else if (PosCashUpRules.joinsSession(req.paymentMethod())
                && (posSettingsService.accurateCashUp(tenantId) || posSettingsService.multiTill(tenantId))) {
            // With several tills on, every sale belongs to its till's session so the till's Z-report is its own (1B-2d).
            // Accurate cash-up (phase 1A-5): card / EFT sales join the open session when there is one.
            // They never block a sale: with no open session they stay unattached, as before.
            sessionId = resolveOpenSession(tenantId, tillId).map(PosCashSession::getId).orElse(null);
        }

        // ── Validate stock (Phase 1B-1a: through the stock port; behaviour unchanged) ──
        PosStockPort stockPort = stock(tenantId);
        List<PosStockPort.Line> stockLines = req.items().stream().map(l -> new PosStockPort.Line(l.catalogueItemId(), l.qty())).toList();
        PosStockPort.SalePlan stockPlan = shortagesOut == null
                ? stockPort.checkSale(tenantId, stockLines, catId -> getCatalogueItemName(tenantId, catId))
                : stockPort.checkSale(tenantId, stockLines, catId -> getCatalogueItemName(tenantId, catId), shortagesOut);

        // ── Build transaction ──────────────────────────────────────────────────
        int    seq    = numberAllocator.next(tenantId, transactionRepo.findMaxTransactionSequence(tenantId));
        String txnNum = "POS-" + String.format("%06d", seq);

        String splitJson = serialiseSplitPayments(req.splitPayments());

        PosTransaction txn = PosTransaction.create(
                tenantId, txnNum,
                req.customerId(), customerName,
                req.paymentMethod(),
                req.amountTendered(),
                req.paymentRef(),
                splitJson,
                sessionId,
                userId, staffName,
                req.notes());
        txn.tagClientTransactionId(clientTxnId);
        transactionRepo.save(txn);

        // ── Build line items and compute totals ────────────────────────────────
        BigDecimal subtotal        = BigDecimal.ZERO;
        BigDecimal totalVat        = BigDecimal.ZERO;
        BigDecimal totalDiscount   = BigDecimal.ZERO;
        List<PosTransactionItem> savedItems = new ArrayList<>();

        // What each item costs now, kept on the line for the margin report (2E). Costing can never stop a sale.
        Map<UUID, BigDecimal> lineCosts = Map.of();
        try {
            lineCosts = stockPort.unitCosts(tenantId, req.items().stream().map(ProcessSaleRequest.SaleLineItem::catalogueItemId)
                    .filter(Objects::nonNull).collect(Collectors.toSet()));
        } catch (RuntimeException e) {
            log.warn("[POS] Could not read item costs for sale margin: {}", e.getMessage());
        }

        boolean inclusivePrices = pricesIncludeVat(tenantId);
        // POS-9c: the server applies any promotion running today (a layby collection is already priced and skips them).
        List<PosPromotionRules.Promo> promos = PosPromotionRules.skipsPromotions(clientTxnId) ? List.of() : runningPromotions(tenantId);
        LocalDate promoDay = LocalDate.now(ZONE_SA);
        List<String> promoNames = new ArrayList<>();
        for (ProcessSaleRequest.SaleLineItem line : req.items()) {
            BigDecimal vatRate = resolveVatRate(tenantId, line.catalogueItemId(), line.taxClass());
            String itemName    = resolveItemName(tenantId, line.catalogueItemId(), line.itemName());
            String sku         = resolveItemSku(tenantId, line.catalogueItemId());
            PosPromotionRules.Match promo = PosPromotionRules.best(promos, line.catalogueItemId(), line.qty(), promoDay);
            BigDecimal linePct = PosPromotionRules.effectivePct(line.discountPct(), promo);
            if (promo != null && promo.pct().compareTo(linePct == null ? BigDecimal.ZERO : linePct) == 0) promoNames.add(promo.name());

            PosTransactionItem item = buildLine(txn.getId(), tenantId, line.catalogueItemId(), itemName, sku,
                    line.qty(), line.unitPrice(), vatRate, linePct, inclusivePrices);
            item.recordTaxClass(taxClassName(tenantId, line.catalogueItemId(), line.taxClass()));
            if (line.catalogueItemId() != null) item.recordCost(lineCosts.get(line.catalogueItemId()));
            transactionItemRepo.save(item);
            savedItems.add(item);

            subtotal      = subtotal.add(item.getUnitPrice().multiply(item.getQty()));
            totalVat      = totalVat.add(item.getVatAmount());
            totalDiscount = totalDiscount.add(item.getDiscountAmount());
        }

        // T3: the totals come from one pure rule, the same one the price-cart call uses, so the till and the sale cannot disagree.
        // (Sale discount on top of line discounts; VAT is taken on what is left after each line's share. Unchanged arithmetic.)
        PosPricingRules.Totals priced = PosPricingRules.totals(savedItems, req.transactionDiscountPct());
        subtotal      = priced.subtotal();
        totalVat      = priced.vat();
        totalDiscount = priced.discount();
        BigDecimal txnDiscountAmt = priced.saleDiscount();
        BigDecimal totalAmount    = priced.total();

        txn.setTotals(subtotal, totalVat, totalDiscount, totalAmount);
        transactionRepo.save(txn);

        // ── Validate cash tendered ─────────────────────────────────────────────
        if ("CASH".equals(req.paymentMethod())) {
            if (req.amountTendered() == null || req.amountTendered().compareTo(totalAmount) < 0) {
                throw new BusinessException("Amount tendered must be >= total amount " + totalAmount);
            }
        }
        if ("SPLIT".equals(req.paymentMethod()) && req.splitPayments() != null) {
            BigDecimal splitTotal = req.splitPayments().stream()
                    .map(SplitPaymentLine::amount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            if (splitTotal.compareTo(totalAmount) != 0) {
                throw new BusinessException("Split payment amounts sum to " + splitTotal
                        + " but total is " + totalAmount + ". They must match exactly.");
            }
        }

        // ── Take the gift card money (G4): inside this transaction, so a card that cannot cover it undoes the sale.
        if (cardTender.any()) cardRedeemer.apply(tenantId, userId, staffName, txn.getId(), totalAmount, cardTender);

        // ── Apply stock deductions ─────────────────────────────────────────────
        stockPort.issueSale(tenantId, stockPlan, txn.getId(), txnNum, userId);

        if (posSettingsService.recordPayments(tenantId)) {
            recordSalePayments(tenantId, txn, req, totalAmount, sessionId, userId);
        }

        log.info("[POS] Sale {} completed. Total: {} {}", txnNum, totalAmount, req.paymentMethod());
        audit(tenantId, "POS_SALE", "POS_TRANSACTION", txn.getId(), auditMap(
                "number", txn.getTransactionNumber(), "total", totalAmount, "method", req.paymentMethod(),
                "lines", req.items().size(), "promotions", promoNames.isEmpty() ? null : String.join(", ", new java.util.LinkedHashSet<>(promoNames)), "saleDiscount", txnDiscountAmt.signum() > 0 ? txnDiscountAmt : null,
                "session", sessionId));
        if (!overrides.isEmpty()) {
            audit(tenantId, "POS_PRICE_OVERRIDE", "POS_TRANSACTION", txn.getId(), auditMap(
                    "number", txn.getTransactionNumber(), "overrides", String.join("; ", overrides)));
        }
        return mapTransaction(txn, savedItems);
    }

    /**
     * Expected cash in the drawer from sales and refunds. Old rule (accurate cash-up off): CASH sales still COMPLETED.
     * New rule (on): cash on CASH sales and on the cash leg of SPLIT sales, whether or not since refunded,
     * minus cash refunds paid from this session.
     */
    /** Expected cash for a session: cash sales less cash refunds, then drops and paid-outs taken off and paid-ins added (2B). */
    private BigDecimal expectedCashFor(TenantId tenantId, UUID sessionId) {
        BigDecimal base = expectedCashBeforeMovements(tenantId, sessionId);
        return cashMovementRepo == null ? base : base.add(cashMovementRepo.netBySession(tenantId, sessionId));
    }

    private BigDecimal expectedCashBeforeMovements(TenantId tenantId, UUID sessionId) {
        if (!posSettingsService.accurateCashUp(tenantId)) {
            return transactionRepo.sumCashSalesBySession(sessionId);
        }
        BigDecimal splitCash = BigDecimal.ZERO;
        for (PosTransaction t : transactionRepo.findSplitSalesBySession(sessionId)) {
            splitCash = splitCash.add(PosCashUpRules.cashPortion(deserialiseSplitPayments(t.getSplitPaymentsJson())));
        }
        return PosCashUpRules.expectedCash(transactionRepo.sumCashSalesInclRefundedBySession(sessionId),
                splitCash, transactionRepo.sumCashRefundsBySession(sessionId));
    }

    /** Writes one payment record per tender in the sale's own transaction. Never refuses a sale; odd input is noted in the audit. */
    private void recordSalePayments(TenantId tenantId, PosTransaction txn, ProcessSaleRequest req, BigDecimal total,
                                    UUID sessionId, UUID userId) {
        List<PosPaymentRules.Leg> legs = PosPaymentRules.legs(req.paymentMethod(), total, req.amountTendered(),
                req.paymentRef(), req.splitPayments());
        UUID till = sessionTill(tenantId, sessionId);
        int written = 0;
        List<String> notes = new ArrayList<>();
        for (PosPaymentRules.Leg leg : legs) {
            if (!PosPaymentRules.recordable(leg)) { notes.add("skipped " + leg.method() + " " + leg.amount()); continue; }
            String ref = PosPaymentRules.storedRef(leg.ref());
            if (ref != null && PosPaymentRules.looksLikeReuse(ref, paymentRepo.saleRefUsed(tenantId, leg.method(), ref))) {
                notes.add("reference used before: " + leg.method() + " " + ref);
            }
            paymentRepo.save(PosPayment.forSale(tenantId, txn.getId(), leg.method(), leg.amount(), leg.tendered(),
                    ref, sessionId, till, userId));
            written++;
        }
        if (!PosPaymentRules.legsMatchTotal(legs, total)) notes.add("tenders do not add up to the total " + total);
        if (!notes.isEmpty()) {
            audit(tenantId, "POS_PAYMENT_NOTE", "POS_TRANSACTION", txn.getId(), auditMap(
                    "number", txn.getTransactionNumber(), "written", written, "notes", String.join("; ", notes)));
        }
    }

    /** Pays a refund back against the original payments made by the same method; any rest is one row with no original. */
    private void recordRefundPayments(TenantId tenantId, PosTransaction refund, List<PosPayment> originals, String method,
                                      BigDecimal amount, UUID sessionId, UUID userId) {
        List<PosPaymentRules.Original> open = originals.stream()
                .map(p -> new PosPaymentRules.Original(p.getId(), p.getMethod(),
                        PosPaymentRules.refundable(p.getAmount(), paymentRepo.sumRefunded(tenantId, p.getId()))))
                .toList();
        UUID till = sessionTill(tenantId, sessionId);
        for (PosPaymentRules.Alloc a : PosPaymentRules.allocateRefund(open, "SPLIT".equals(method) ? null : method, amount)) {
            if (a.method() == null || !PosPaymentRules.isRecordableMethod(a.method())) continue;
            paymentRepo.save(PosPayment.forRefund(tenantId, refund.getId(), a.method(), a.amount(), null,
                    a.originalId(), sessionId, till, userId));
        }
    }

    private UUID sessionTill(TenantId tenantId, UUID sessionId) {
        if (sessionId == null) return null;
        return cashSessionRepo.findById(sessionId).map(PosCashSession::getTillId).orElse(null);
    }

    @Transactional(readOnly = true)
    public List<PaymentResponse> getPayments(TenantId tenantId, UUID transactionId) {
        transactionRepo.findByIdAndTenantId(transactionId, tenantId)
                .orElseThrow(() -> new NotFoundException("Transaction " + transactionId + " not found"));
        return paymentRepo.findByTransaction(tenantId, transactionId).stream()
                .map(p -> new PaymentResponse(p.getId(), p.getDirection(), p.getMethod(), p.getAmount(), p.getAmountTendered(),
                        PosPaymentRules.change(new PosPaymentRules.Leg(p.getMethod(), p.getAmount(), p.getAmountTendered(), null)),
                        p.getProviderRef(), p.getStatus(), p.getOriginalPaymentId(), p.getCreatedAt()))
                .toList();
    }

    /** Builds an audit detail map from key, value pairs; null values are left out. */
    private static java.util.Map<String, Object> auditMap(Object... kv) {
        java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            if (kv[i + 1] != null) m.put((String) kv[i], kv[i + 1] instanceof UUID ? kv[i + 1].toString() : kv[i + 1]);
        }
        return m;
    }

    /** Writes one audit row. The write joins this transaction, so an action that cannot be recorded does not happen. */
    private void audit(TenantId tenantId, String action, String itemType, UUID itemId, java.util.Map<String, Object> after) {
        trail.record(tenantId, action, itemType, itemId, null, after);
    }

    private List<String> priceViolations(TenantId tenantId, ProcessSaleRequest req, BigDecimal maxDiscountPct) {
        List<String> found = new ArrayList<>();
        for (ProcessSaleRequest.SaleLineItem line : req.items()) {
            BigDecimal cataloguePrice = null;
            String name = line.itemName();
            if (line.catalogueItemId() != null) {
                var item = catalogueFacade.findItemById(tenantId, line.catalogueItemId()).orElse(null);
                if (item != null) {
                    cataloguePrice = item.defaultPrice();
                    name = item.name();
                }
            }
            PosSaleRules.priceControlViolation(name, line.catalogueItemId() != null, cataloguePrice,
                            line.unitPrice(), line.discountPct(), maxDiscountPct)
                    .ifPresent(found::add);
        }
        PosSaleRules.transactionDiscountViolation(req.transactionDiscountPct(), maxDiscountPct).ifPresent(found::add);
        return found;
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // Refunds
    // ═══════════════════════════════════════════════════════════════════════════

    /** Existing entry point: the caller has manager rights (no refund limit), as before phase 1A-8. */
    @Transactional
    public TransactionResponse processRefund(TenantId tenantId, UUID originalTxnId,
                                             UUID userId, String staffName,
                                             ProcessRefundRequest req) {
        return processRefund(tenantId, originalTxnId, userId, staffName, req, true);
    }

    @Transactional
    public TransactionResponse processRefund(TenantId tenantId, UUID originalTxnId,
                                             UUID userId, String staffName,
                                             ProcessRefundRequest req, boolean managerRights) {
        return processRefund(tenantId, originalTxnId, userId, staffName, req, managerRights, null);
    }

    /** {@code tillId} matters only when the tenant has several tills on (phase 1B-2b). */
    @Transactional
    public TransactionResponse processRefund(TenantId tenantId, UUID originalTxnId,
                                             UUID userId, String staffName,
                                             ProcessRefundRequest req, boolean managerRights, UUID tillId) {
        return processRefund(tenantId, originalTxnId, userId, staffName, req, managerRights, tillId, false);
    }

    /** {@code viaExchange} (phase 2D) skips only the "refund the way it was paid" check: an exchange settles as store credit by design. */
    TransactionResponse processRefund(TenantId tenantId, UUID originalTxnId,
                                      UUID userId, String staffName,
                                      ProcessRefundRequest req, boolean managerRights, UUID tillId, boolean viaExchange) {
        PosRefundRules.reasonCodeProblem(req.reasonCode()).ifPresent(msg -> { throw new BusinessException(msg); });
        // POS-1 (B1): an unknown refund method used to reach the database and fail there with a 409; refuse it by name here.
        PosRefundRules.methodProblem(req.refundMethod()).ifPresent(msg -> { throw new BusinessException(msg); });
        // POS-1 (B2): zero, negative and repeated lines are refused before they are compared with what was sold.
        PosRefundRules.linesProblem(req.items() == null ? null : req.items().stream()
                .map(l -> new PosRefundRules.Line(l.transactionItemId(), l.qtyReturned())).toList())
                .ifPresent(msg -> { throw new BusinessException(msg); });
        // POS-1 (B7): the sale is locked for the rest of this transaction, so two refunds (or a refund and a void) of the same sale queue up
        // and the second one sees what the first one did.
        PosTransaction original = transactionRepo.findByIdAndTenantIdForUpdate(originalTxnId, tenantId)
                .orElseThrow(() -> new NotFoundException("Transaction not found"));

        if (original.isVoided()) {
            throw new BusinessException("Cannot refund a voided transaction");
        }
        // G4b: a sale a gift card paid for is refunded back onto the card (see below); the refund is stored as VOUCHER and cannot take another method.
        final boolean cardPaid = cardRedeemer != null && cardRedeemer.paidByCard(tenantId, original.getId());
        if (cardPaid && viaExchange) cardRedeemer.refuseIfPaidByCard(tenantId, original.getId());
        // G5b: the refund of a card-paid sale may instead be given as store credit (asked for by name). The card is then left as it is and the value comes
        // back as a new store-credit card, issued by the separate step. Without that, it goes back to the card(s) as before.
        final boolean asStoreCredit = cardPaid && !viaExchange && "STORE_CREDIT".equals(req.refundMethod());
        final boolean backToCard = cardPaid && !asStoreCredit;
        if (asStoreCredit && original.getCustomerId() == null) {
            throw new BusinessException("Store credit belongs to a customer; this sale has none. Refund it back to the card instead.");
        }

        List<PosTransactionItem> originalItems = transactionItemRepo.findByTransactionId(originalTxnId);

        // Validate refund lines against original
        Map<UUID, PosTransactionItem> originalItemMap = originalItems.stream()
                .collect(Collectors.toMap(PosTransactionItem::getId, i -> i));

        for (ProcessRefundRequest.RefundLine line : req.items()) {
            PosTransactionItem orig = originalItemMap.get(line.transactionItemId());
            if (orig == null) {
                throw new BusinessException("Item " + line.transactionItemId()
                        + " does not belong to transaction " + original.getTransactionNumber());
            }
            // Check cumulative already-refunded qty
            BigDecimal alreadyRefunded = getAlreadyRefundedQty(tenantId, original.getId(),
                    line.transactionItemId());
            BigDecimal maxRefundable   = orig.getQty().subtract(alreadyRefunded);
            if (line.qtyReturned().compareTo(maxRefundable) > 0) {
                throw new BusinessException("Cannot refund " + line.qtyReturned() + " of '"
                        + orig.getItemName() + "'. Max refundable: " + maxRefundable);
            }
        }

        // What happens to each returned item (2D). Checked before anything is written.
        List<PosDispositionRules.Choice> choices = new ArrayList<>();
        try {
            for (ProcessRefundRequest.RefundLine line : req.items()) {
                choices.add(new PosDispositionRules.Choice(originalItemMap.get(line.transactionItemId()).getCatalogueItemId(),
                        PosDispositionRules.parse(line.disposition())));
            }
        } catch (IllegalArgumentException e) {
            throw new BusinessException(e.getMessage());
        }
        String dispositionConflict = PosDispositionRules.conflict(choices, id -> getCatalogueItemName(tenantId, id));
        if (dispositionConflict != null) throw new BusinessException(dispositionConflict);

        // Resolve refund method
        String refundMethod = req.refundMethod() != null ? req.refundMethod() : original.getPaymentMethod();
        if (backToCard) {
            if (req.refundMethod() != null && !"VOUCHER".equals(req.refundMethod())) {
                throw new BusinessException("This sale was paid by gift card, so the refund goes back to the card, not by " + req.refundMethod() + ".");
            }
            refundMethod = "VOUCHER";
        }

        // Payment records (1B-3): a refund goes back by a way the sale was paid, unless a manager chooses otherwise.
        // Only when records are kept and this sale has them; older sales are not held to it.
        boolean recording = posSettingsService.recordPayments(tenantId);
        List<PosPayment> originalPayments = recording
                ? paymentRepo.findByTransaction(tenantId, originalTxnId).stream()
                        .filter(p -> "SALE".equals(p.getDirection()) && "CONFIRMED".equals(p.getStatus())).toList()
                : List.of();
        final String chosenMethod = refundMethod;   // a lambda below cannot capture refundMethod, which is reassigned above
        if (recording && !viaExchange && req.refundMethod() != null && !originalPayments.isEmpty() && !managerRights
                && originalPayments.stream().noneMatch(p -> p.getMethod().equals(chosenMethod))) {
            throw new BusinessException("This sale was not paid by " + refundMethod
                    + ". A refund goes back the way it was paid; ask a manager to refund another way.");
        }

        // Cash session for cash refunds
        UUID sessionId = null;
        if ("CASH".equals(refundMethod) || posSettingsService.accurateCashUp(tenantId)
                || nonNullNetRefunds(tenantId) || posSettingsService.multiTill(tenantId)) {
            // Cash refunds always joined the session. With accurate cash-up or ledger netting on, every refund does
            // (only CASH ones reduce expected cash; all of them are taken off the session's posted sales).
            sessionId = resolveOpenSession(tenantId, tillId)
                    .map(s -> s.getId()).orElse(null);
        }
        // POS-1 (B14): cash leaves the drawer, so a shift must be open for the cash-up to see it (a cash sale already needs one).
        if ("CASH".equals(refundMethod) && sessionId == null) {
            throw new BusinessException(noOpenSessionMessage(tenantId, tillId).replace("before processing CASH sales", "before refunding in CASH"));
        }

        int    seq    = numberAllocator.next(tenantId, transactionRepo.findMaxTransactionSequence(tenantId));
        String refNum = "REF-" + String.format("%06d", seq);

        PosTransaction refund = PosTransaction.createRefund(
                tenantId, refNum, originalTxnId, req.reason(),
                original.getCustomerId(), original.getCustomerName(),
                refundMethod, sessionId, userId, staffName);
        transactionRepo.save(refund);

        BigDecimal subtotal = BigDecimal.ZERO;
        BigDecimal totalVat = BigDecimal.ZERO;
        List<PosTransactionItem> refundItems = new ArrayList<>();
        List<PosStockPort.Line> stockReturns = new ArrayList<>();
        List<PosStockPort.Line> damagedReturns = new ArrayList<>();

        for (ProcessRefundRequest.RefundLine line : req.items()) {
            PosTransactionItem orig = originalItemMap.get(line.transactionItemId());

            // Refund item reuses original unit price, vat rate, discount
            PosTransactionItem refundItem;
            if (orig.isPriceIncludesVat()) {
                // T2b: a line sold at a VAT-inclusive price takes back its stored amounts; recomputing from a rounded unit price could be a cent out.
                BigDecimal[] earlier = earlierRefundedOfLine(tenantId, originalTxnId, orig);
                PosInclusiveRules.RefundLine back = PosInclusiveRules.refundLineAfterEarlier(orig.getLineTotal(), orig.getVatAmount(),
                        orig.getDiscountAmount(), orig.getQty(), line.qtyReturned(), earlier[0], earlier[1], earlier[2]);
                refundItem = PosTransactionItem.createInclusive(
                        refund.getId(), tenantId.getValue(),
                        orig.getCatalogueItemId(), orig.getItemName(), orig.getSku(),
                        line.qtyReturned(), orig.getUnitPrice(),
                        orig.getVatRate(), orig.getDiscountPct(), back.discount(), back.vat(), back.gross());
            } else {
                refundItem = PosTransactionItem.create(
                    refund.getId(), tenantId.getValue(),
                    orig.getCatalogueItemId(), orig.getItemName(), orig.getSku(),
                    line.qtyReturned(), orig.getUnitPrice(),
                    orig.getVatRate(), orig.getDiscountPct());
            }
            refundItem.linkToOriginal(orig.getId());
            refundItem.recordTaxClass(orig.getTaxClass());     // a return is in the class the sale was in
            refundItem.recordCost(orig.getUnitCost());     // a return takes back the cost the sale carried (2E)
            transactionItemRepo.save(refundItem);
            refundItems.add(refundItem);

            // An inclusive line's price already holds its VAT: its share of the subtotal is net of it, so subtotal + VAT = total still holds.
            subtotal = subtotal.add(refundItem.isPriceIncludesVat()
                    ? refundItem.getLineTotal().subtract(refundItem.getVatAmount())
                    : refundItem.getUnitPrice().multiply(refundItem.getQty()));
            totalVat = totalVat.add(refundItem.getVatAmount());

            PosDispositionRules.Disposition disposition = PosDispositionRules.parse(line.disposition());
            refundItem.recordDisposition(disposition.name());
            (disposition == PosDispositionRules.Disposition.DAMAGED ? damagedReturns : stockReturns)
                    .add(new PosStockPort.Line(orig.getCatalogueItemId(), line.qtyReturned()));
        }
        // Return stock (one call for the whole refund)
        if (damagedReturns.isEmpty()) {
            stock(tenantId).returnForRefund(tenantId, stockReturns, original.getId(),
                    refund.getId(), refNum, original.getTransactionNumber(), userId);
        } else {
            stock(tenantId).returnForRefund(tenantId, stockReturns, damagedReturns, original.getId(),
                    refund.getId(), refNum, original.getTransactionNumber(), userId);
        }

        BigDecimal totalAmount = refundItems.stream()
                .map(PosTransactionItem::getLineTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        // Phase 1A-6 (F-07): refund what was actually paid. A sale discount is not on the lines, so lines priced
        // from the sale would refund more than the customer paid. Scale by paid / sum of lines; a refund that
        // completes the return takes exactly what is left, so the pieces add up to the amount paid.
        BigDecimal linesSum = originalItems.stream().map(PosTransactionItem::getLineTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (linesSum.signum() > 0 && original.getTotalAmount().compareTo(linesSum) != 0) {
            // this refund's lines are already saved, so the cumulative figure includes it
            boolean completes = originalItems.stream().allMatch(oi ->
                    getAlreadyRefundedQty(tenantId, original.getId(), oi.getId()).compareTo(oi.getQty()) >= 0);
            List<PosTransaction> earlier = transactionRepo
                    .findByOriginalTransactionIdAndTenantId(originalTxnId, tenantId).stream()
                    .filter(r -> !r.getId().equals(refund.getId()) && r.isCompleted()).toList();
            BigDecimal earlierTotal = earlier.stream().map(PosTransaction::getTotalAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal earlierVat   = earlier.stream().map(PosTransaction::getVatAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal scaledTotal = completes
                    ? original.getTotalAmount().subtract(earlierTotal).max(BigDecimal.ZERO)
                    : PosRefundRules.scale(totalAmount, original.getTotalAmount(), linesSum);
            BigDecimal scaledVat = completes
                    ? original.getVatAmount().subtract(earlierVat).max(BigDecimal.ZERO)
                    : PosRefundRules.scale(totalVat, original.getTotalAmount(), linesSum);
            totalAmount = scaledTotal;
            totalVat    = scaledVat;
        }

        if (!managerRights) {
            PosRefundRules.refundLimitProblem(totalAmount, posSettingsService.refundLimit(tenantId))
                    .ifPresent(msg -> { throw new BusinessException(msg); });
        }

        if (backToCard) cardRedeemer.checkRefundFitsCards(tenantId, original.getId(), totalAmount);

        refund.setTotals(subtotal, totalVat, BigDecimal.ZERO, totalAmount);
        transactionRepo.save(refund);
        if (backToCard) cardRedeemer.returnForRefund(tenantId, original.getId(), refund.getId(), totalAmount, userId, staffName);

        // FIX: was original.markRefunded() called unconditionally — the
        // comment above it said "if fully refunded" but the code never
        // actually checked that condition. Refunding one item out of five
        // marked the entire transaction REFUNDED, misrepresenting a sale
        // that was 80% still legitimate and unreturned.
        //
        // Reuses getAlreadyRefundedQty() (already used above to validate
        // this refund's requested quantities) rather than introducing a
        // second way of computing the same thing — called here after the
        // new refund is saved, so its sum now includes this refund too.
        // Only marks REFUNDED once every original line item's cumulative
        // refunded quantity has caught up to what was originally sold.
        boolean fullyRefunded = originalItems.stream().allMatch(origItem ->
                getAlreadyRefundedQty(tenantId, original.getId(), origItem.getId())
                        .compareTo(origItem.getQty()) >= 0);
        if (fullyRefunded) {
            original.markRefunded();
            transactionRepo.save(original);
        }

        if (recording) {
            recordRefundPayments(tenantId, refund, originalPayments, refundMethod, totalAmount, sessionId, userId);
        }

        audit(tenantId, "POS_REFUND", "POS_TRANSACTION", refund.getId(), auditMap(
                "number", refNum, "original", original.getTransactionNumber(), "total", totalAmount,
                "method", refundMethod, "reasonCode", req.reasonCode(), "reason", req.reason(),
                "damagedLines", damagedReturns.size()));
        log.info("[POS] Refund {} processed against {}. Amount: {}", refNum,
                original.getTransactionNumber(), totalAmount);
        return mapTransaction(refund, refundItems);
    }

    /** A linked customer's sales and refunds, newest first, with totals over all of them (phase 3, C2). POS's own records only. */
    @Transactional
    public CustomerPurchasesResponse customerPurchases(TenantId tenantId, UUID customerId, Integer page, Integer size) {
        int p = PosCustomerHistoryRules.page(page), n = PosCustomerHistoryRules.size(size);
        // POS-7 (POPIA): who looked at a customer's purchases is recorded (first page only, so paging does not flood the trail).
        if (p == 0) audit(tenantId, "POS_CUSTOMER_HISTORY_VIEWED", "CUSTOMER", customerId, auditMap("customerId", customerId));
        Object[] s = firstRow(transactionRepo.customerSalesTotals(tenantId, customerId));
        Object[] r = firstRow(transactionRepo.customerRefundTotals(tenantId, customerId));
        BigDecimal salesTotal = money(s[1]), refundsTotal = money(r[1]);
        Instant last = (Instant) s[2];
        var rows = transactionRepo.customerHistory(tenantId, customerId, org.springframework.data.domain.PageRequest.of(p, n));
        List<CustomerPurchasesResponse.Row> out = rows.getContent().stream().map(t -> new CustomerPurchasesResponse.Row(
                t.getId(), t.getTransactionNumber(), t.getCreatedAt(), PosCustomerHistoryRules.kind(t.getOriginalTransactionId()),
                t.getStatus(), t.getTotalAmount(), t.getPaymentMethod(),
                PosCustomerHistoryRules.itemSummary(transactionItemRepo.findByTransactionId(t.getId()).stream()
                        .map(PosTransactionItem::getItemName).toList()))).toList();
        return new CustomerPurchasesResponse(customerId, ((Number) s[0]).longValue(), salesTotal, ((Number) r[0]).longValue(), refundsTotal,
                PosCustomerHistoryRules.net(salesTotal, refundsTotal), last, out, rows.getTotalElements(), p, n);
    }

    private static Object[] firstRow(List<Object[]> rows) {
        return rows == null || rows.isEmpty() ? new Object[]{0L, BigDecimal.ZERO, null} : rows.get(0);
    }
    private static BigDecimal money(Object o) { return o == null ? BigDecimal.ZERO : new BigDecimal(o.toString()); }

    /** Type-ahead for the till's customer box. Nothing is returned for fewer than two characters or when CRM is not wired. */
    @Transactional(readOnly = true)
    public List<CustomerPick> searchCustomers(TenantId tenantId, String text) {
        if (crmFacade == null) return List.of();
        return crmFacade.searchActiveCustomers(tenantId, text, 10).stream()
                .map(c -> new CustomerPick(c.id(), c.name(), c.email(), c.phone(), c.isBlocked()))
                .toList();
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // Exchanges (phase 2D)
    // ═══════════════════════════════════════════════════════════════════════════

    /**
     * Returns items from one earlier sale and sells new ones in a single step. It reuses {@link #processRefund} and
     * {@link #processSale}, so every rule on those still applies, and links the two with one exchange id. All or nothing.
     * The returned amount is settled as store credit and taken again on the sale as a voucher leg, so the drawer moves
     * only by the difference the customer pays. A cheaper exchange is refused in this slice.
     */
    @Transactional
    public ExchangeResponse processExchange(TenantId tenantId, UUID originalTxnId, UUID userId, String staffName,
                                            ExchangeRequest req, boolean managerRights, UUID tillId) {
        if (!posSettingsService.exchanges(tenantId)) {
            throw new BusinessException("Exchanges are not turned on. A manager can turn them on in POS settings.");
        }
        if (req == null || req.returnItems() == null || req.returnItems().isEmpty()
                || req.newItems() == null || req.newItems().isEmpty()) {
            throw new BusinessException("An exchange needs at least one item coming back and one going out.");
        }
        PosTransaction original = transactionRepo.findByIdAndTenantIdForUpdate(originalTxnId, tenantId)
                .orElseThrow(() -> new NotFoundException("Transaction not found"));
        if (cardRedeemer != null) cardRedeemer.refuseIfPaidByCard(tenantId, original.getId());
        if (original.getOriginalTransactionId() != null) {
            throw new BusinessException("Only a sale can be exchanged, not a refund.");
        }
        if ("ACCOUNT".equals(original.getPaymentMethod())) {
            throw new BusinessException("A sale on account cannot be exchanged yet. Refund and sell separately.");
        }

        // 1. Price what is going out (the same price as the sale will take; the sale itself checks it again).
        BigDecimal newTotal = BigDecimal.ZERO;
        for (ProcessSaleRequest.SaleLineItem line : req.newItems()) {
            if (line.qty() == null || line.unitPrice() == null) {
                throw new BusinessException("Every new item needs a quantity and a price.");
            }
            newTotal = newTotal.add(buildLine(null, tenantId, line.catalogueItemId(), "quote", null,
                    line.qty(), line.unitPrice(), resolveVatRate(tenantId, line.catalogueItemId(), line.taxClass()), line.discountPct(),
                    pricesIncludeVat(tenantId)).getLineTotal());
        }

        // 2. The refund (store credit, no cash moves).
        TransactionResponse refundResp = processRefund(tenantId, originalTxnId, userId, staffName,
                new ProcessRefundRequest(req.returnItems(), "STORE_CREDIT", req.reason(), req.reasonCode()),
                managerRights, tillId, true);

        PosExchangeRules.Settlement settlement = PosExchangeRules.settle(refundResp.totalAmount(), newTotal);
        String problem = PosExchangeRules.lowerProblem(settlement);
        if (problem == null) problem = PosExchangeRules.differenceMethodProblem(settlement, req.differenceMethod());
        if (problem == null && settlement.kind() == PosExchangeRules.Kind.CUSTOMER_PAYS && "CASH".equals(req.differenceMethod())
                && (req.amountTendered() == null || req.amountTendered().compareTo(settlement.difference()) < 0)) {
            problem = "Cash handed over must cover the difference of R" + settlement.difference() + ".";
        }
        if (problem != null) throw new BusinessException(problem);   // rolls the refund back too

        // 3. The sale, paid by the returned amount as a voucher leg plus the difference.
        TransactionResponse saleResp = processSale(tenantId, userId, staffName, new ProcessSaleRequest(
                original.getCustomerId(), original.getCustomerName(), req.newItems(),
                "SPLIT", null, null,
                PosExchangeRules.saleLegs(refundResp.totalAmount(), settlement, req.differenceMethod(), req.amountTendered(), req.paymentRef()),
                null, null, req.notes()), managerRights, tillId, false);

        // 4. Link the two rows.
        UUID exchangeId = UUID.randomUUID();
        for (UUID id : List.of(refundResp.id(), saleResp.id())) {
            PosTransaction row = transactionRepo.findByIdAndTenantId(id, tenantId).orElseThrow();
            row.linkExchange(exchangeId);
            transactionRepo.save(row);
        }
        audit(tenantId, "POS_EXCHANGE", "POS_TRANSACTION", saleResp.id(), auditMap(
                "exchange", exchangeId, "original", original.getTransactionNumber(), "refund", refundResp.transactionNumber(),
                "sale", saleResp.transactionNumber(), "returned", refundResp.totalAmount(), "new", saleResp.totalAmount(),
                "customerPays", settlement.difference(), "method", req.differenceMethod()));
        return new ExchangeResponse(exchangeId, refundResp.totalAmount(), saleResp.totalAmount(), settlement.difference(),
                refundResp, saleResp);
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // Transactions
    // ═══════════════════════════════════════════════════════════════════════════

    @Transactional(readOnly = true)
    public Page<TransactionResponse> getTransactions(TenantId tenantId, Pageable pageable) {
        return transactionRepo.findAll(tenantId, pageable).map(t -> {
            List<PosTransactionItem> items = transactionItemRepo.findByTransactionId(t.getId());
            return mapTransaction(t, items);
        });
    }

    @Transactional(readOnly = true)
    public TransactionResponse getTransaction(TenantId tenantId, UUID id) {
        PosTransaction txn = transactionRepo.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new NotFoundException("Transaction " + id + " not found"));
        List<PosTransactionItem> items = transactionItemRepo.findByTransactionId(id);
        return mapTransaction(txn, items);
    }

    @Transactional
    public TransactionResponse voidTransaction(TenantId tenantId, UUID id,
                                               VoidTransactionRequest req, UUID userId) {
        PosTransaction txn = transactionRepo.findByIdAndTenantIdForUpdate(id, tenantId)
                .orElseThrow(() -> new NotFoundException("Transaction not found"));

        if (txn.isVoided()) {
            throw new BusinessException("Transaction " + txn.getTransactionNumber() + " is already voided");
        }
        // Phase 1A-7 (F-08): a refund cannot be voided (that would put its stock back a second time) and a
        // fully refunded sale has nothing left to void.
        PosRefundRules.voidRefusal(txn.getOriginalTransactionId() != null, txn.isRefunded())
                .ifPresent(msg -> { throw new BusinessException(msg); });
        // G4b: what a gift card paid goes back on the card, in this transaction; a card that cannot take it stops the void.
        if (cardRedeemer != null && cardRedeemer.paidByCard(tenantId, txn.getId())
                && transactionRepo.findByOriginalTransactionIdAndTenantId(txn.getId(), tenantId).stream()
                        .anyMatch(r -> r.isCompleted() && "STORE_CREDIT".equals(r.getPaymentMethod()))) {
            // Part of this sale was already given back as store credit; putting all the card money back as well would pay it twice.
            throw new BusinessException("Part of this gift-card sale was already refunded as store credit, so it cannot be voided. Ask a manager.");
        }
        // POS-6 (B8): a sale in a closed shift is refunded, not voided, so the ledger and the cash-up stay right.
        boolean hasSession = txn.getCashSessionId() != null;
        boolean sessionClosed = hasSession && cashSessionRepo.findByIdAndTenantId(txn.getCashSessionId(), tenantId).map(PosCashSession::isClosed).orElse(false);
        LocalDate madeOn = txn.getCreatedAt() == null ? null : txn.getCreatedAt().atZone(ZONE_SA).toLocalDate();
        PosVoidRules.refusal(hasSession, sessionClosed, txn.getInvoiceId() != null, madeOn, LocalDate.now(ZONE_SA))
                .ifPresent(msg -> { throw new BusinessException(msg); });
        if (cardRedeemer != null) cardRedeemer.returnForVoid(tenantId, txn.getId(), userId);

        // Reverse stock movements
        List<PosTransactionItem> items = transactionItemRepo.findByTransactionId(id);
        List<PosStockPort.Line> stockRestores = new ArrayList<>();
        for (PosTransactionItem item : items) {
            if (item.getCatalogueItemId() == null) continue;
            // Phase 1A-7: only what has not already come back through a refund
            BigDecimal restore = PosRefundRules.qtyToRestore(item.getQty(),
                    getAlreadyRefundedQty(tenantId, id, item.getId()));
            if (restore.signum() == 0) continue;
            stockRestores.add(new PosStockPort.Line(item.getCatalogueItemId(), restore));
        }
        stock(tenantId).returnForVoid(tenantId, stockRestores,
                id, txn.getTransactionNumber(), req.reason(), userId);

        txn.voidTransaction(req.reason());
        transactionRepo.save(txn);
        if (paymentRepo != null) {
            // Rows exist only if records were kept for this sale; reversing is the same whatever the setting is now.
            paymentRepo.findByTransaction(tenantId, id).forEach(p -> { p.reverse(); paymentRepo.save(p); });
        }
        audit(tenantId, "POS_VOID", "POS_TRANSACTION", id, auditMap(
                "number", txn.getTransactionNumber(), "total", txn.getTotalAmount(), "reason", req.reason()));
        log.info("[POS] Transaction {} voided by {}. Reason: {}", txn.getTransactionNumber(), userId, req.reason());
        return mapTransaction(txn, items);
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // Receipt
    // ═══════════════════════════════════════════════════════════════════════════

    public ReceiptResponse getReceipt(TenantId tenantId, UUID transactionId) {
        return getReceipt(tenantId, transactionId, null);
    }

    /**
     * Not read-only: with the tenant's "store receipts" setting on, the first request stores the receipt and
     * every later one returns that stored copy, marked as a reprint, and is logged. With it off (the default)
     * nothing is written and the receipt is built fresh each time, as before.
     */
    @Transactional
    public ReceiptResponse getReceipt(TenantId tenantId, UUID transactionId, UUID userId) {
        ReceiptResponse built = buildReceipt(tenantId, transactionId);
        if (!posSettingsService.storeReceipts(tenantId)) return built;

        String json;
        try {
            json = objectMapper.writeValueAsString(built);
        } catch (Exception e) {
            log.warn("[POS] Could not store receipt for {}: {}", transactionId, e.toString());
            return built; // printing must never fail because the copy could not be kept
        }
        java.util.Map<String, Object> row = jdbc.queryForMap(
                "INSERT INTO pos_receipts (id, tenant_id, transaction_id, snapshot, print_count, issued_by, last_printed_by) "
                        + "VALUES (?, ?, ?, ?, 1, ?, ?) "
                        + "ON CONFLICT (tenant_id, transaction_id) DO UPDATE SET "
                        + "print_count = pos_receipts.print_count + 1, last_printed_at = NOW(), last_printed_by = EXCLUDED.last_printed_by "
                        + "RETURNING print_count, snapshot",
                UUID.randomUUID(), tenantId.getValue(), transactionId, json, userId, userId);
        int count = ((Number) row.get("print_count")).intValue();
        audit(tenantId, PosReceiptRules.isReprint(count) ? "POS_RECEIPT_REPRINT" : "POS_RECEIPT_ISSUED",
                "POS_TRANSACTION", transactionId, auditMap("number", built.transactionNumber(), "printCount", count));
        if (!PosReceiptRules.isReprint(count)) return built;
        try {
            ReceiptResponse stored = objectMapper.readValue((String) row.get("snapshot"), ReceiptResponse.class);
            return withHtml(stored, PosReceiptRules.markReprint(stored.htmlReceipt(), count));
        } catch (Exception e) {
            log.warn("[POS] Stored receipt for {} could not be read, returning a fresh copy: {}", transactionId, e.toString());
            return withHtml(built, PosReceiptRules.markReprint(built.htmlReceipt(), count));
        }
    }

    private static ReceiptResponse withHtml(ReceiptResponse r, String html) {
        return new ReceiptResponse(r.tenantName(), r.tenantAddress(), r.tenantPhone(), r.tenantVatNumber(),
                r.transactionNumber(), r.createdAt(), r.cashierName(), r.customerName(), r.items(),
                r.subtotal(), r.discountAmount(), r.vatAmount(), r.totalAmount(),
                r.paymentMethod(), r.amountTendered(), r.changeGiven(), r.paymentRef(), r.footerMessage(), html);
    }

    private ReceiptResponse buildReceipt(TenantId tenantId, UUID transactionId) {
        PosTransaction txn = transactionRepo.findByIdAndTenantId(transactionId, tenantId)
                .orElseThrow(() -> new NotFoundException("Transaction not found"));
        List<PosTransactionItem> items = transactionItemRepo.findByTransactionId(transactionId);

        // FIX: was hardcoded literals — "HandyFlow Business" as the tenant
        // name (not the actual business's name), empty address/phone, null
        // VAT number, with a comment admitting these were placeholders.
        // Confirmed the frontend never even called this endpoint at all
        // (it built its own separate, simpler receipt inline instead) — so
        // fixing only the frontend to call this endpoint wouldn't have
        // helped; this endpoint itself needed fixing first.
        //
        // Now pulls the real tenants.name/phone/vat_number/address columns
        // (V9__tenant_company_details.sql — the same columns the Invoicing
        // module's PDF generation already relies on). address is JSONB
        // ({street, suburb, city, province, postalCode}, the same shape
        // used for CRM customer addresses elsewhere in this codebase) —
        // flattened into a single display line for the receipt.
        TenantProfile profile = fetchTenantProfile(tenantId);
        String tenantName    = profile.name();
        String tenantAddress = profile.address();
        String tenantPhone   = profile.phone();
        String tenantVatNum  = profile.vatNumber();

        List<ReceiptResponse.ReceiptLineItem> lineItems = items.stream().map(i ->
                new ReceiptResponse.ReceiptLineItem(
                        i.getItemName(), i.getSku(), i.getQty(), i.getUnitPrice(),
                        i.getDiscountPct(), i.getVatRate(), i.getLineTotal())
        ).toList();

        String html = buildHtmlReceipt(txn, items, tenantName, tenantAddress, tenantPhone, tenantVatNum);

        // FIX: vatAmount and discountAmount were passed in each other's
        // positional slots — the record declares (subtotal, discountAmount,
        // vatAmount, totalAmount) but this call passed (subtotal, VAT,
        // discount, total). Compiles fine since records take positional
        // args with no named-parameter checking, but every receipt showed
        // the real VAT amount labelled "Discount" and the real discount
        // amount labelled "VAT" — confirmed against a real receipt where a
        // R575 total (subtotal R500 + correct 15% VAT of R75, no discount
        // at all) displayed as "Discount -R75 / VAT R0", making the totals
        // look like they didn't add up when the underlying math was
        // actually correct throughout — only the two labels were swapped.
        return new ReceiptResponse(
                tenantName, tenantAddress, tenantPhone, tenantVatNum,
                txn.getTransactionNumber(), txn.getCreatedAt(),
                txn.getServedByName(), txn.getCustomerName(),
                lineItems,
                txn.getSubtotal(), txn.getDiscountAmount(), txn.getVatAmount(), txn.getTotalAmount(),
                txn.getPaymentMethod(), txn.getAmountTendered(), txn.getChangeGiven(),
                txn.getPaymentRef(),
                "Thank you for your business!",
                html);
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // Z-Report
    // ═══════════════════════════════════════════════════════════════════════════

    @Transactional(readOnly = true)
    public ZReportResponse getZReport(TenantId tenantId, UUID sessionId) {
        PosCashSession session = cashSessionRepo.findByIdAndTenantId(sessionId, tenantId)
                .orElseThrow(() -> new NotFoundException("Cash session not found"));

        // Use session open/close times as the date range
        Instant from = session.getOpenedAt();
        Instant to   = session.isClosed() ?
                session.getClosedAt() : Instant.now();

        // A till's session reports its own sales (phase 1B-2d); a session with no till keeps the time-range report as before.
        boolean ownSales = session.getTillId() != null;

        // Payment method breakdown
        List<Object[]> pmRows = ownSales ? transactionRepo.sumByPaymentMethodBySession(sessionId)
                : transactionRepo.sumByPaymentMethodBetween(tenantId, from, to);
        List<ZReportResponse.PaymentMethodBreakdown> byPm = pmRows.stream().map(r ->
                new ZReportResponse.PaymentMethodBreakdown(
                        (String) r[0],
                        ((Number) r[1]).intValue(),
                        (BigDecimal) r[2])
        ).toList();

        // Top 10 items
        List<Object[]> topRows = ownSales ? transactionRepo.topItemsBySession(sessionId, PageRequest.of(0, 10))
                : transactionRepo.topItemsBetween(tenantId, from, to, PageRequest.of(0, 10));
        List<ZReportResponse.TopItem> topItems = topRows.stream().map(r ->
                new ZReportResponse.TopItem(
                        (String) r[0],
                        (BigDecimal) r[1],
                        (BigDecimal) r[2])
        ).toList();

        BigDecimal grossSales   = ownSales ? transactionRepo.sumTotalSalesBySession(sessionId)
                : transactionRepo.sumSalesBetween(tenantId, from, to);
        long       txCount      = ownSales ? transactionRepo.countBySession(sessionId)
                : transactionRepo.countSalesBetween(tenantId, from, to);

        // FIX (HandyFlow BOS Discovery doc, Section 60/66): was
        // BigDecimal.ZERO hardcoded for totalVat/totalDiscount and
        // BigDecimal.ZERO/0 hardcoded for totalRefunds/refundCount,
        // despite PosTransaction already storing real per-transaction
        // vatAmount/discountAmount (see setTotals() calls in
        // processSale()/processRefund() above) — every VAT-registered
        // tenant's end-of-day report was showing zero VAT/discount
        // regardless of actual sales, and refunds never appeared at all.
        // Backed by two new aggregate queries on PosTransactionRepository
        // (sumVatAndDiscountBetween, sumRefundsBetween), same filter
        // shape as sumByPaymentMethodBetween/topItemsBetween above.
        Object[] vatAndDiscount = ownSales ? transactionRepo.sumVatAndDiscountBySession(sessionId)
                : transactionRepo.sumVatAndDiscountBetween(tenantId, from, to);
        BigDecimal totalVat      = (BigDecimal) vatAndDiscount[0];
        BigDecimal totalDiscount = (BigDecimal) vatAndDiscount[1];

        long       refundCount;
        BigDecimal totalRefunds;
        if (ownSales) {
            refundCount  = transactionRepo.countRefundsBySession(sessionId);
            totalRefunds = transactionRepo.sumRefundTotalBySession(sessionId);
        } else {
            Object[] refundData = transactionRepo.sumRefundsBetween(tenantId, from, to);
            refundCount  = ((Number) refundData[0]).longValue();
            totalRefunds = (BigDecimal) refundData[1];
        }

        BigDecimal expectedCash = session.isClosed()
                ? session.getExpectedCash()
                : expectedCashFor(tenantId, sessionId);

        return new ZReportResponse(
                session.getId(), session.getSessionNumber(),
                session.getOpenedAt().atZone(ZONE_SA).toLocalDate(),
                session.getOpenedByName(), session.getClosedByName(),
                session.getOpenedAt(), session.getClosedAt(),
                grossSales,
                totalVat,
                totalDiscount,
                // FIX: netSales was hardcoded to grossSales — same bug
                // family as totalVat/totalDiscount/totalRefunds above,
                // just less visible since the field name doesn't say
                // "refunds". Now nets out real refunds for the period.
                grossSales.subtract(totalRefunds),
                (int) txCount,
                (int) refundCount,
                totalRefunds,
                session.getOpeningFloat(),
                expectedCash,
                session.getClosingFloat(),
                session.getCashVariance(),
                byPm,
                topItems);
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // Stock Items
    // ═══════════════════════════════════════════════════════════════════════════

    @Transactional(readOnly = true)
    public Page<StockItemResponse> getStockItems(TenantId tenantId, Pageable pageable) {
        if (onSupplyChain(tenantId)) {
            var rows = new ArrayList<>(supplyChainRows(tenantId));
            rows.sort(java.util.Comparator.comparing(
                    za.co.handyflow.platform.supplychain.application.StockFacade.StockRow::updatedAt,
                    java.util.Comparator.nullsLast(java.util.Comparator.reverseOrder())));
            int from = pageable.isUnpaged() ? 0 : (int) Math.min(pageable.getOffset(), rows.size());
            int to   = pageable.isUnpaged() ? rows.size() : Math.min(from + pageable.getPageSize(), rows.size());
            return new org.springframework.data.domain.PageImpl<>(
                    rows.subList(from, to).stream().map(r -> mapSupplyChainRow(tenantId, r)).toList(), pageable, rows.size());
        }
        return stockItemRepo.findAll(tenantId, pageable).map(s -> mapStockItem(tenantId, s));
    }

    @Transactional(readOnly = true)
    public List<StockItemResponse> getLowStockItems(TenantId tenantId) {
        if (onSupplyChain(tenantId)) {
            return supplyChainRows(tenantId).stream().filter(r -> r.isLow())
                    .map(r -> mapSupplyChainRow(tenantId, r)).toList();
        }
        return stockItemRepo.findLowStock(tenantId).stream()
                .map(s -> mapStockItem(tenantId, s))
                .toList();
    }

    @Transactional
    public StockItemResponse createStockItem(TenantId tenantId, CreateStockItemRequest req) {
        requirePosStock(tenantId);
        stockItemRepo.findByTenantIdAndCatalogueItemId(tenantId, req.catalogueItemId())
                .ifPresent(existing -> {
                    throw new BusinessException("Stock item already exists for this catalogue item");
                });

        PosStockItem item = PosStockItem.create(
                tenantId, req.catalogueItemId(),
                req.qtyOnHand(), req.reorderLevel(),
                req.reorderQty(), req.costPrice(), req.location());
        stockItemRepo.save(item);

        // Record opening stock movement if qty > 0
        if (req.qtyOnHand() != null && req.qtyOnHand().compareTo(BigDecimal.ZERO) > 0) {
            PosStockMovement movement = PosStockMovement.create(
                    tenantId.getValue(), item.getId(),
                    "OPENING", req.qtyOnHand(),
                    BigDecimal.ZERO, req.qtyOnHand(),
                    null, null, "Opening stock", null);
            movementRepo.save(movement);
        }

        return mapStockItem(tenantId, item);
    }

    @Transactional
    public StockItemResponse updateStockItem(TenantId tenantId, UUID id, UpdateStockItemRequest req) {
        requirePosStock(tenantId);
        PosStockItem item = stockItemRepo.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new NotFoundException("Stock item not found"));
        item.update(req.reorderLevel(), req.reorderQty(), req.costPrice(), req.location());
        stockItemRepo.save(item);
        return mapStockItem(tenantId, item);
    }

    @Transactional(readOnly = true)
    public StockItemResponse lookupByBarcode(TenantId tenantId, String barcode) {
        if (onSupplyChain(tenantId)) {
            return catalogueFacade.findItemByBarcode(tenantId, barcode)
                    .flatMap(item -> stockFacade.existingStoreLocation(tenantId)
                            .flatMap(loc -> stockFacade.stockOf(tenantId, loc, item.id())))
                    .map(r -> mapSupplyChainRow(tenantId, r))
                    .orElseThrow(() -> new NotFoundException("No stock item found for barcode: " + barcode));
        }
        // Find catalogue item by barcode, then find stock item
        return catalogueFacade.findItemByBarcode(tenantId, barcode)
                .flatMap(item -> stockItemRepo.findByTenantIdAndCatalogueItemId(tenantId, item.id()))
                .map(s -> mapStockItem(tenantId, s))
                .orElseThrow(() -> new NotFoundException("No stock item found for barcode: " + barcode));
    }

    @Transactional(readOnly = true)
    public List<StockMovementResponse> getStockMovements(TenantId tenantId, UUID stockItemId) {
        if (onSupplyChain(tenantId)) {
            return stockFacade.movements(tenantId, stockItemId, 200)
                    .orElseThrow(() -> new NotFoundException("Stock item not found"))
                    .stream().map(m -> new StockMovementResponse(m.id(), tenantId.getValue(), stockItemId, m.movementType(),
                            m.qtyChange(), m.qtyBefore(), m.qtyAfter(), m.referenceType(), m.referenceId(),
                            m.notes(), m.createdBy(), m.createdAt()))
                    .toList();
        }
        stockItemRepo.findByIdAndTenantId(stockItemId, tenantId)
                .orElseThrow(() -> new NotFoundException("Stock item not found"));
        return movementRepo.findByStockItemIdOrderByCreatedAtDesc(stockItemId).stream()
                .map(m -> new StockMovementResponse(m.getId(), m.getTenantId(), m.getStockItemId(), m.getMovementType(),
                        m.getQtyChange(), m.getQtyBefore(), m.getQtyAfter(), m.getReferenceType(), m.getReferenceId(),
                        m.getNotes(), m.getCreatedBy(), m.getCreatedAt()))
                .toList();
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // Stock Adjustments
    // ═══════════════════════════════════════════════════════════════════════════

    @Transactional
    public StockAdjustmentResponse createAdjustment(TenantId tenantId,
                                                    CreateStockAdjustmentRequest req,
                                                    UUID userId) {
        requirePosStock(tenantId);
        int    seq = adjustmentRepo.findMaxAdjustmentSequence(tenantId) + 1;
        String num = "ADJ" + String.format("%05d", seq);

        PosStockAdjustment adj = PosStockAdjustment.create(
                tenantId, num, req.reason(), req.notes(), userId);
        adjustmentRepo.save(adj);

        List<PosStockAdjustmentItem> lines = new ArrayList<>();
        for (CreateStockAdjustmentRequest.AdjustmentLine line : req.lines()) {
            PosStockItem stockItem = stockItemRepo.findByIdAndTenantId(line.stockItemId(), tenantId)
                    .orElseThrow(() -> new NotFoundException("Stock item not found: " + line.stockItemId()));

            PosStockAdjustmentItem adjItem = PosStockAdjustmentItem.create(
                    adj.getId(), stockItem.getId(),
                    stockItem.getQtyOnHand(), line.qtyActual());
            adjustmentItemRepo.save(adjItem);
            lines.add(adjItem);
        }

        return mapAdjustment(tenantId, adj, lines);
    }

    @Transactional
    public StockAdjustmentResponse applyAdjustment(TenantId tenantId, UUID adjustmentId, UUID userId) {
        requirePosStock(tenantId);
        PosStockAdjustment adj = adjustmentRepo.findByIdAndTenantId(adjustmentId, tenantId)
                .orElseThrow(() -> new NotFoundException("Adjustment not found"));

        if (adj.isApplied()) {
            throw new BusinessException("Adjustment " + adj.getAdjustmentNumber() + " is already applied");
        }

        List<PosStockAdjustmentItem> lines = adjustmentItemRepo.findByAdjustmentId(adjustmentId);
        for (PosStockAdjustmentItem line : lines) {
            PosStockItem stockItem = stockItemRepo.findByIdAndTenantId(line.getStockItemId(), tenantId)
                    .orElseThrow(() -> new NotFoundException("Stock item not found"));

            BigDecimal qtyBefore = stockItem.getQtyOnHand();
            stockItem.setQty(line.getQtyActual());
            stockItemRepo.save(stockItem);

            if (line.getQtyDifference().compareTo(BigDecimal.ZERO) != 0) {
                String movType = adj.getReason().equals("WASTE") || adj.getReason().equals("DAMAGE")
                        || adj.getReason().equals("EXPIRY") ? "WASTE" : "ADJUSTMENT";
                PosStockMovement movement = PosStockMovement.create(
                        tenantId.getValue(), stockItem.getId(),
                        movType, line.getQtyDifference(),
                        qtyBefore, line.getQtyActual(),
                        "ADJUSTMENT", adjustmentId,
                        adj.getReason() + ": " + (adj.getNotes() != null ? adj.getNotes() : ""),
                        userId);
                movementRepo.save(movement);
            }
        }

        adj.apply(userId);
        adjustmentRepo.save(adj);
        log.info("[POS] Stock adjustment {} applied by {}", adj.getAdjustmentNumber(), userId);
        return mapAdjustment(tenantId, adj, lines);
    }

    @Transactional(readOnly = true)
    public Page<StockAdjustmentResponse> getAdjustments(TenantId tenantId, Pageable pageable) {
        return adjustmentRepo.findAll(tenantId, pageable).map(adj -> {
            List<PosStockAdjustmentItem> lines = adjustmentItemRepo.findByAdjustmentId(adj.getId());
            return mapAdjustment(tenantId, adj, lines);
        });
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // Purchase Orders
    // ═══════════════════════════════════════════════════════════════════════════

    @Transactional(readOnly = true)
    public Page<PurchaseOrderResponse> getPurchaseOrders(TenantId tenantId, Pageable pageable) {
        return purchaseOrderRepo.findAll(tenantId, pageable).map(po -> {
            List<PosPurchaseOrderItem> items = purchaseOrderItemRepo.findByPurchaseOrderId(po.getId());
            return mapPurchaseOrder(po, items);
        });
    }

    @Transactional
    public PurchaseOrderResponse createPurchaseOrder(TenantId tenantId, UUID userId,
                                                     CreatePurchaseOrderRequest req) {
        requirePosStock(tenantId);
        int    seq = purchaseOrderRepo.findMaxOrderSequence(tenantId) + 1;
        String num = "PO-" + String.format("%05d", seq);

        PosPurchaseOrder po = PosPurchaseOrder.create(
                tenantId, num, req.supplierId(), req.supplierName(),
                req.expectedDate(), req.notes(), userId);
        purchaseOrderRepo.save(po);

        BigDecimal subtotal = BigDecimal.ZERO;
        BigDecimal vatTotal = BigDecimal.ZERO;
        List<PosPurchaseOrderItem> items = new ArrayList<>();

        for (CreatePurchaseOrderRequest.PurchaseOrderLine line : req.items()) {
            String itemName = resolveItemName(tenantId, line.catalogueItemId(), line.itemName());
            // FIX (VAT consolidation pass): line.vatRate() is genuinely
            // nullable at the DTO level (no validation constrains it —
            // confirmed directly against CreatePurchaseOrderRequest) and
            // was previously passed straight through to
            // PosPurchaseOrderItem.create(), whose own internal fallback
            // (a hardcoded BigDecimal.valueOf(15)) was the only thing
            // resolving it — unlike CatalogueItem's and
            // PosTransactionItem's equivalent entity-level fallbacks,
            // this one was actually reachable via a real, unprotected
            // call path, not dead defensive code. Resolved here instead,
            // matching the same pattern CatalogueService.createItem()/
            // updateItem() already use — the entity's own fallback stays
            // in place as a backstop, now genuinely unreachable too.
            BigDecimal poVatRate = line.vatRate() != null ? line.vatRate() : vatRateProvider.ratePercent();
            PosPurchaseOrderItem poItem = PosPurchaseOrderItem.create(
                    po.getId(), tenantId.getValue(),
                    line.catalogueItemId(), itemName,
                    line.qtyOrdered(), line.unitCost(), poVatRate);
            purchaseOrderItemRepo.save(poItem);
            items.add(poItem);

            BigDecimal lineSub = line.unitCost().multiply(line.qtyOrdered());
            BigDecimal vat     = lineSub.multiply(poItem.getVatRate())
                    .divide(VAT_DIVISOR, 2, RoundingMode.HALF_UP);
            subtotal = subtotal.add(lineSub);
            vatTotal = vatTotal.add(vat);
        }

        po.setTotals(subtotal, vatTotal, subtotal.add(vatTotal));
        po.markOrdered();
        purchaseOrderRepo.save(po);

        return mapPurchaseOrder(po, items);
    }

    @Transactional
    public PurchaseOrderResponse receiveStock(TenantId tenantId, UUID poId,
                                              ReceiveStockRequest req, UUID userId) {
        requirePosStock(tenantId);
        PosPurchaseOrder po = purchaseOrderRepo.findByIdAndTenantId(poId, tenantId)
                .orElseThrow(() -> new NotFoundException("Purchase order not found"));

        if (!po.isOrdered()) {
            throw new BusinessException("Purchase order " + po.getOrderNumber()
                    + " cannot receive stock in status: " + po.getStatus());
        }

        List<PosPurchaseOrderItem> poItems = purchaseOrderItemRepo.findByPurchaseOrderId(poId);
        Map<UUID, PosPurchaseOrderItem> poItemMap = poItems.stream()
                .collect(Collectors.toMap(PosPurchaseOrderItem::getId, i -> i));

        for (ReceiveStockRequest.ReceivedLine line : req.lines()) {
            PosPurchaseOrderItem poItem = poItemMap.get(line.itemId());
            if (poItem == null) continue;

            poItem.receiveQty(line.qtyReceived());
            purchaseOrderItemRepo.save(poItem);

            if (poItem.getCatalogueItemId() != null) {
                PosStockItem stockItem = stockItemRepo
                        .findByTenantIdAndCatalogueItemId(tenantId, poItem.getCatalogueItemId())
                        .orElse(null);
                if (stockItem != null) {
                    BigDecimal qtyBefore = stockItem.getQtyOnHand();
                    stockItem.adjustQty(line.qtyReceived());
                    stockItem.updateCostPrice(poItem.getUnitCost()); // update to latest cost
                    stockItemRepo.save(stockItem);

                    PosStockMovement movement = PosStockMovement.create(
                            tenantId.getValue(), stockItem.getId(),
                            "PURCHASE", line.qtyReceived(),
                            qtyBefore, stockItem.getQtyOnHand(),
                            "PURCHASE_ORDER", poId,
                            "Received against PO " + po.getOrderNumber(), userId);
                    movementRepo.save(movement);
                }
            }
        }

        // Update PO status
        boolean allReceived = poItems.stream().allMatch(PosPurchaseOrderItem::isFullyReceived);
        if (allReceived) {
            po.markReceived();
        } else {
            po.markPartiallyReceived();
        }
        purchaseOrderRepo.save(po);

        return mapPurchaseOrder(po, poItems);
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // Private helpers
    // ═══════════════════════════════════════════════════════════════════════════

    /**
     * FIX: backlog 1.6/10.1. See closeCashSession()'s own call-site
     * comment for the full rationale (batched-per-session, sales-only,
     * single clearing account rather than per-payment-method splitting).
     * This was the piece that was missing — the call site landed, this
     * method definition didn't, which would have been a compile error.
     */
    private void postSessionSalesJournal(TenantId tenantId, PosCashSession session) {
        PosPostingRules.Outcome outcome;
        // P5: note the post as due before trying it, so a shift that never gets an outcome is a recorded fact.
        session.markJournalPending();
        cashSessionRepo.save(session);
        try {
            outcome = attemptSessionJournal(tenantId, session);
        } catch (RuntimeException e) {
            outcome = PosPostingRules.failed(e.getMessage());
        }
        // The session keeps what happened, so a manager can see a failed post instead of hunting through logs (1B-4).
        session.recordJournal(outcome.status(), outcome.error());
        if (outcome.entryId() != null) session.recordPostedAmounts(outcome.entryId(), outcome.total());
        cashSessionRepo.save(session);
    }

    /**
     * POS-6: paid-outs (Dr expense) and cash drops (Dr safe or bank) leave the drawer, so they leave the cash account too. A separate journal
     * under its own key, only for types the business gave an account for. A failure is queued in Accounting and never undoes the close.
     */
    private void postCashMovesJournal(TenantId tenantId, PosCashSession session) {
        if (ledgerCodes == null) return;
        String key = PostingKeys.of("pos", "session-cash-moves", session.getId());
        try {
            if (seams != null && seams.skip(tenantId, "accounting", "pos:session-closed")) return;
            var codes = ledgerCodes.get(tenantId);
            var totals = ledgerCodes.movementTotals(session.getId());
            var plan = PosCashMovesRules.plan(totals.get("PAID_OUT"), totals.get("DROP"), codes.paidOut() != null, codes.drop() != null);
            if (plan == null) return;
            PosSettingsService.LedgerConfig cfg = posSettingsService.ledgerConfig(tenantId);
            if (cfg == null) cfg = PosSettingsService.LedgerConfig.DEFAULT;
            UUID cashId = findAccountingAccountByCode(tenantId, cfg.cashCode());
            UUID paidId = plan.paidOut().signum() > 0 ? findAccountingAccountByCode(tenantId, codes.paidOut()) : null;
            UUID dropId = plan.drop().signum() > 0 ? findAccountingAccountByCode(tenantId, codes.drop()) : null;
            String missing = cashId == null ? cfg.cashCode()
                    : (plan.paidOut().signum() > 0 && paidId == null) ? codes.paidOut()
                    : (plan.drop().signum() > 0 && dropId == null) ? codes.drop() : null;
            if (missing != null) {
                accountingFacade.recordPostingFailure(tenantId, key, "POS session " + session.getSessionNumber() + " paid-outs and drops were not posted",
                        "Account " + missing + " is not in the chart of accounts. Use \"Post again\" on the session once it is added.");
                return;
            }
            BigDecimal none = null;
            String n = session.getSessionNumber();
            List<CreateJournalEntryRequest.JournalLineRequest> lines = new ArrayList<>();
            if (plan.paidOut().signum() > 0) lines.add(new CreateJournalEntryRequest.JournalLineRequest(paidId, "POS paid-outs — " + n, plan.paidOut(), none));
            if (plan.drop().signum() > 0) lines.add(new CreateJournalEntryRequest.JournalLineRequest(dropId, "POS cash drops — " + n, plan.drop(), none));
            lines.add(new CreateJournalEntryRequest.JournalLineRequest(cashId, "POS cash out of drawer — " + n, none, plan.total()));
            accountingFacade.postOnceOrRecord(tenantId, key, new CreateJournalEntryRequest(
                    PosPostingRules.journalDate(posSettingsService.journalOnShiftDate(tenantId), session.getClosedAt(), LocalDate.now()),
                    "POS paid-outs and drops: " + n, n, "MANUAL", lines));
        } catch (RuntimeException e) {
            log.error("[POS] Could not post paid-outs and drops for session={}: {}", session.getSessionNumber(), e.getMessage(), e);
            try {
                accountingFacade.recordPostingFailure(tenantId, key, "POS session " + session.getSessionNumber() + " paid-outs and drops were not posted",
                        (e.getMessage() == null ? "Unexpected error" : e.getMessage()) + ". Use \"Post again\" on the session once it is fixed.");
            } catch (RuntimeException again) {
                log.error("[POS] Could not queue that failure either: {}", again.getMessage());
            }
        }
    }

    /** What the shift's journal would hold if it were built now (the same sums the post uses); null when there is nothing to post. */
    private PosLedgerRules.Plan currentJournalPlan(PosSettingsService.LedgerConfig cfg, UUID sid) {
        BigDecimal totalSales;
        BigDecimal vatTotal;
        if (cfg.netRefunds()) {
            // Net of refunds attached to this session (phase 1A-10)
            totalSales = nz(transactionRepo.sumTotalSalesInclRefundedBySession(sid)).subtract(nz(transactionRepo.sumRefundTotalBySession(sid)));
            vatTotal   = nz(transactionRepo.sumVatInclRefundedBySession(sid)).subtract(nz(transactionRepo.sumRefundVatBySession(sid)));
        } else {
            totalSales = nz(transactionRepo.sumTotalSalesBySession(sid));
            vatTotal   = nz(transactionRepo.sumVatBySession(sid));
        }
        return PosLedgerRules.plan(totalSales, vatTotal, cfg.netRefunds());
    }

    private PosPostingRules.Outcome attemptSessionJournal(TenantId tenantId, PosCashSession session) {
        if (seams != null && seams.skip(tenantId, "accounting", "pos:session-closed")) return PosPostingRules.skipped();
        PosSettingsService.LedgerConfig cfg = posSettingsService.ledgerConfig(tenantId);
        if (cfg == null) cfg = PosSettingsService.LedgerConfig.DEFAULT;

        UUID sid = session.getId();
        PosLedgerRules.Plan plan = currentJournalPlan(cfg, sid);
        if (plan == null) {
            log.info("[POS] Session {} had nothing to post", session.getSessionNumber());
            return PosPostingRules.notDue();
        }
        String key = PostingKeys.of("pos", "session-closed", sid);
        boolean handedToAccounting = false;

        try {
            UUID cashAccountId    = findAccountingAccountByCode(tenantId, cfg.cashCode());
            UUID revenueAccountId = findAccountingAccountByCode(tenantId, cfg.revenueCode());
            if (cashAccountId == null || revenueAccountId == null) {
                String why = "account " + (cashAccountId == null ? cfg.cashCode() : cfg.revenueCode()) + " is not in the chart of accounts";
                ledgerNotPosted(tenantId, key, session, why);
                return PosPostingRules.failed(why);
            }
            UUID vatAccountId = null;
            if (plan.vat().signum() > 0) {
                vatAccountId = findAccountingAccountByCode(tenantId, cfg.vatCode());
                if (vatAccountId == null) {
                    String why = "VAT output account " + cfg.vatCode() + " is not in the chart of accounts";
                    ledgerNotPosted(tenantId, key, session, why);
                    return PosPostingRules.failed(why);
                }
            }

            String n = session.getSessionNumber();
            BigDecimal none = null;
            List<CreateJournalEntryRequest.JournalLineRequest> lines = new ArrayList<>();
            PosLedgerCodesService.Codes codes = ledgerCodes == null ? PosLedgerCodesService.Codes.NONE : ledgerCodes.get(tenantId);
            PosTenderRules.Split tender = new PosTenderRules.Split(plan.total(), BigDecimal.ZERO, BigDecimal.ZERO);
            UUID cardAccountId = null;
            UUID eftAccountId = null;
            if (ledgerCodes != null && PosTenderRules.anyCode(codes.card(), codes.eft())) {
                var net = ledgerCodes.tenderNet(sid, cfg.netRefunds());
                tender = PosTenderRules.split(plan.total(), plan.reversed(), net.get("CARD"), net.get("EFT"),
                        codes.card() != null, codes.eft() != null);
                if (tender.card().signum() > 0) {
                    cardAccountId = findAccountingAccountByCode(tenantId, codes.card());
                    if (cardAccountId == null) {
                        String why = "account " + codes.card() + " (card) is not in the chart of accounts";
                        ledgerNotPosted(tenantId, key, session, why);
                        return PosPostingRules.failed(why);
                    }
                }
                if (tender.eft().signum() > 0) {
                    eftAccountId = findAccountingAccountByCode(tenantId, codes.eft());
                    if (eftAccountId == null) {
                        String why = "account " + codes.eft() + " (EFT) is not in the chart of accounts";
                        ledgerNotPosted(tenantId, key, session, why);
                        return PosPostingRules.failed(why);
                    }
                }
            }
            if (!plan.reversed()) {
                if (tender.card().signum() > 0) lines.add(new CreateJournalEntryRequest.JournalLineRequest(cardAccountId, "POS card sales — " + n, tender.card(), none));
                if (tender.eft().signum() > 0) lines.add(new CreateJournalEntryRequest.JournalLineRequest(eftAccountId, "POS EFT sales — " + n, tender.eft(), none));
                if (tender.cash().signum() > 0) lines.add(new CreateJournalEntryRequest.JournalLineRequest(cashAccountId, "POS sales — " + n, tender.cash(), none));
                lines.add(new CreateJournalEntryRequest.JournalLineRequest(revenueAccountId, "POS revenue — " + n, none, plan.revenue()));
                if (vatAccountId != null) lines.add(new CreateJournalEntryRequest.JournalLineRequest(vatAccountId, "POS VAT output — " + n, none, plan.vat()));
            } else {
                // Refunds in the session exceed its sales: post the difference the other way round.
                if (tender.card().signum() > 0) lines.add(new CreateJournalEntryRequest.JournalLineRequest(cardAccountId, "POS card refunds — " + n, none, tender.card()));
                if (tender.eft().signum() > 0) lines.add(new CreateJournalEntryRequest.JournalLineRequest(eftAccountId, "POS EFT refunds — " + n, none, tender.eft()));
                if (tender.cash().signum() > 0) lines.add(new CreateJournalEntryRequest.JournalLineRequest(cashAccountId, "POS net refunds — " + n, none, tender.cash()));
                lines.add(new CreateJournalEntryRequest.JournalLineRequest(revenueAccountId, "POS revenue reversed — " + n, plan.revenue(), none));
                if (vatAccountId != null) lines.add(new CreateJournalEntryRequest.JournalLineRequest(vatAccountId, "POS VAT output reversed — " + n, plan.vat(), none));
            }

            CreateJournalEntryRequest req = new CreateJournalEntryRequest(
                    PosPostingRules.journalDate(posSettingsService.journalOnShiftDate(tenantId), session.getClosedAt(), LocalDate.now()),
                    "POS session closed: " + n, n, "MANUAL", lines);

            handedToAccounting = true;
            var posted = accountingFacade.postOnceOrRecord(tenantId, key, req);
            log.info("[POS] Posted sales journal for session={} tenant={} net={}", n, tenantId, plan.total());
            // Keep what the ledger actually holds (an earlier post under the same key keeps its own amounts).
            return posted == null ? PosPostingRules.posted() : PosPostingRules.posted(posted.id(), posted.totalDebit());
        } catch (Exception e) {
            log.error("[POS] Failed to post sales journal for session={} tenant={}: {}",
                    session.getSessionNumber(), tenantId, e.getMessage(), e);
            // postOnceOrRecord keeps its own failures in Accounting's posting-problems queue. Anything that went wrong
            // before the hand-over (account lookup, building the entry) used to be only in the log; now it is queued too.
            if (!handedToAccounting) {
                try {
                    accountingFacade.recordPostingFailure(tenantId, key,
                            "POS session " + session.getSessionNumber() + " sales were not posted to the ledger",
                            (e.getMessage() == null ? "Unexpected error" : e.getMessage())
                                    + ". Use \"Post again\" on the session once it is fixed.");
                } catch (Exception again) {
                    log.error("[POS] Could not queue the posting failure for session={}: {}", session.getSessionNumber(), again.getMessage());
                }
            }
            return PosPostingRules.failed(e.getMessage());
        }
    }

    /** A posting that cannot be built is put in Accounting's posting-problems queue, not only in a log. */
    private void ledgerNotPosted(TenantId tenantId, String key, PosCashSession session, String reason) {
        log.warn("[POS] Session {} sales not posted for tenant={}: {}", session.getSessionNumber(), tenantId, reason);
        accountingFacade.recordPostingFailure(tenantId, key,
                "POS session " + session.getSessionNumber() + " sales were not posted to the ledger", reason
                + ". Fix the chart of accounts or the POS ledger settings, then use \"Post again\" on the session.");
    }

    private boolean nonNullNetRefunds(TenantId tenantId) {
        PosSettingsService.LedgerConfig c = posSettingsService.ledgerConfig(tenantId);
        return c != null && c.netRefunds();
    }

    private static BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }

    /**
     * Sales less refunds per till or per cashier for a date range (phase 2A). Read-only. A refund counts against the person
     * or till that processed it, in the period it was processed. Voided sales are left out. Days run in South African time.
     */
    @Transactional(readOnly = true)
    public SalesByResponse salesBy(TenantId tenantId, java.time.LocalDate from, java.time.LocalDate to, String groupBy) {
        PosSalesByRules.GroupBy by;
        try {
            PosSalesByRules.checkRange(from, to);
            by = PosSalesByRules.GroupBy.parse(groupBy);
        } catch (IllegalArgumentException e) {
            throw new BusinessException(e.getMessage());
        }
        Instant start = from.atStartOfDay(ZONE_SA).toInstant();
        Instant end   = to.plusDays(1).atStartOfDay(ZONE_SA).toInstant();
        List<PosSalesByRules.Row> sales, refunds;
        if (by == PosSalesByRules.GroupBy.TILL) {
            Map<UUID, String> names = new HashMap<>();
            if (tillRepo != null) tillRepo.findAllForTenant(tenantId).forEach(t -> names.put(t.getId(), t.getCode() + " · " + t.getName()));
            sales   = tillRows(transactionRepo.salesByTill(tenantId, start, end), names);
            refunds = tillRows(transactionRepo.refundsByTill(tenantId, start, end), names);
        } else {
            sales   = cashierRows(transactionRepo.salesByCashier(tenantId, start, end));
            refunds = cashierRows(transactionRepo.refundsByCashier(tenantId, start, end));
        }
        List<PosSalesByRules.Group> groups = PosSalesByRules.merge(sales, refunds);
        return new SalesByResponse(by.name(), from, to, ZONE_SA.getId(),
                groups.stream().map(PosService::salesLine).collect(Collectors.toList()),
                salesLine(PosSalesByRules.totals(groups)));
    }

    /**
     * Which POS takings reached the ledger (OD-16 step 1). Read-only: it posts nothing and changes nothing. Sales are
     * grouped by the shift they belong to and by how that shift's journal went. Days run in South African time, at most 366.
     */
    @Transactional(readOnly = true)
    public LedgerReconResponse ledgerReconciliation(TenantId tenantId, java.time.LocalDate from, java.time.LocalDate to) {
        try {
            PosSalesByRules.checkRange(from, to);
        } catch (IllegalArgumentException e) {
            throw new BusinessException(e.getMessage());
        }
        Instant start = from.atStartOfDay(ZONE_SA).toInstant();
        Instant end   = to.plusDays(1).atStartOfDay(ZONE_SA).toInstant();
        List<PosLedgerReconRules.Row> rows = new ArrayList<>();
        for (Object[] o : transactionRepo.reconSales(tenantId, start, end))   rows.add(reconRow(o, false));
        for (Object[] o : transactionRepo.reconRefunds(tenantId, start, end)) rows.add(reconRow(o, true));

        Map<UUID, PosCashSession> sessions = new HashMap<>();
        Set<UUID> ids = rows.stream().map(PosLedgerReconRules.Row::shiftId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<UUID, PosLedgerReconRules.Shift> shifts = new HashMap<>();
        if (!ids.isEmpty()) {
            for (PosCashSession s : cashSessionRepo.findAllById(ids)) {
                if (!tenantId.equals(s.getTenantId())) continue;   // never read another business's shift
                sessions.put(s.getId(), s);
                String status = s.getJournalStatus();
                String confirmed = null;
                // POS's own record can be behind Accounting (a retry from Accounting's queue does not tell POS): ask the source.
                if (s.isClosed() && needsConfirming(status) && accountingFacade != null) {
                    var found = accountingFacade.findPostedEntry(tenantId, PostingKeys.of("pos", "session-closed", s.getId()));
                    if (found != null && found.isPresent() && found.get().isPosted()) {
                        status = PosPostingRules.POSTED;
                        confirmed = found.get().entryNumber();
                    }
                }
                shifts.put(s.getId(), new PosLedgerReconRules.Shift(s.getId(), s.getSessionNumber(), s.getStatus(),
                        status, s.getJournalError(), confirmed));
            }
        }
        PosLedgerReconRules.Result r = PosLedgerReconRules.build(rows, shifts);
        List<LedgerReconResponse.Bucket> buckets = r.buckets().stream().map(b -> new LedgerReconResponse.Bucket(
                b.bucket().name(), b.bucket().label, b.bucket().explanation, b.bucket().notInLedger(), b.shifts(),
                b.salesCount(), b.salesTotal(), b.refundsCount(), b.refundsTotal(), b.net())).toList();
        List<LedgerReconResponse.Tender> tenders = r.tenders().stream().map(t -> new LedgerReconResponse.Tender(
                t.bucket().name(), t.tender(), t.salesTotal(), t.refundsTotal(), t.net())).toList();
        boolean capped = r.shifts().size() > 500;
        // A shift that is in the ledger may since have changed (a refund or void after close). Compare what its journal holds
        // with what it would post now. Checked for at most 200 shifts; nothing is reposted or edited.
        PosSettingsService.LedgerConfig driftCfg = posSettingsService.ledgerConfig(tenantId);
        if (driftCfg == null) driftCfg = PosSettingsService.LedgerConfig.DEFAULT;
        Map<UUID, BigDecimal[]> drift = new HashMap<>();
        int driftChecked = 0, differing = 0;
        for (var sl : r.shifts()) {
            if (sl.bucket() != PosLedgerReconRules.Bucket.POSTED || driftChecked >= 200) continue;
            PosCashSession sess = sessions.get(sl.id());
            if (sess == null || sess.getJournalTotal() == null) continue;
            driftChecked++;
            PosLedgerRules.Plan now = currentJournalPlan(driftCfg, sess.getId());
            BigDecimal current = now == null ? BigDecimal.ZERO : now.total();
            drift.put(sl.id(), new BigDecimal[]{sess.getJournalTotal(), current});
            if (PosPostingRules.differs(sess.getJournalTotal(), current)) differing++;
        }
        List<LedgerReconResponse.Shift> shiftLines = r.shifts().stream().limit(500).map(s -> {
            BigDecimal[] d = drift.get(s.id());
            return new LedgerReconResponse.Shift(
                s.id(), s.number(), s.bucket().name(), PostingKeys.of("pos", "session-closed", s.id()), s.journalError(), s.confirmedEntry(),
                d == null ? null : d[0], d == null ? null : d[1], d == null ? null : PosPostingRules.differs(d[0], d[1]),
                s.salesCount(), s.salesTotal(), s.refundsCount(), s.refundsTotal(), s.net(),
                s.tenders().stream().map(t -> new LedgerReconResponse.ShiftTender(t.tender(), t.salesCount(), t.salesTotal(),
                        t.refundsCount(), t.refundsTotal(), t.net())).toList());
        }).toList();
        List<String> notes = List.of(
                "For a closed shift that POS does not have as posted, the report asks Accounting whether a journal exists under the shift's key, so a post that was retried from Accounting's queue shows as in the ledger. For other shifts \"In the ledger\" means POS recorded a successful post.",
                "Each shift lists its takings by payment method, as POS recorded them, to compare with card and bank settlements. POS cannot see settlements. A split sale appears under SPLIT, not by its parts, and a refund is listed under the payment method recorded on the refund itself.",
                "For shifts in the ledger, the total the journal holds is compared with what the shift would post now. A difference is shown, never fixed: a posted journal is not edited, and a correction is for an accountant. Only the first 200 shifts are compared, and only shifts posted since this check was added have an amount to compare.",
                "POS holds no invoice references for sales, so none are shown. Account sales and tax invoices are not built yet.",
                "A shift's journal is posted once under its posting key, so POS cannot post one shift twice. A duplicate created outside POS (for example a manual journal for the same takings) is for the accountant to look for; use the posting key to find POS's own entry.",
                "POS does not know accounting periods. Dates here are the days the sales were made, in South African time.",
                "Takings by payment method use the sale's own method. A split sale appears as SPLIT.");
        return new LedgerReconResponse(from, to, ZONE_SA.getId(), buckets, tenders, shiftLines, capped, r.notInLedgerNet(), differing, driftChecked, notes);
    }

    /**
     * Items POS sold in a period that the catalogue holds no item type for (S1). POS counts such an item as stock.
     * Read-only. Looks at up to 500 distinct items, most sold first; days run in South African time, at most 366.
     */
    @Transactional(readOnly = true)
    public UntypedItemsResponse untypedItems(TenantId tenantId, java.time.LocalDate from, java.time.LocalDate to) {
        try {
            PosSalesByRules.checkRange(from, to);
        } catch (IllegalArgumentException e) {
            throw new BusinessException(e.getMessage());
        }
        Instant start = from.atStartOfDay(ZONE_SA).toInstant();
        Instant end   = to.plusDays(1).atStartOfDay(ZONE_SA).toInstant();
        List<Object[]> raw = transactionRepo.catalogueItemsSold(tenantId, start, end,
                PageRequest.of(0, PosUntypedItemsRules.MAX_ITEMS + 1));
        boolean capped = raw.size() > PosUntypedItemsRules.MAX_ITEMS;
        List<PosUntypedItemsRules.Sold> sold = new ArrayList<>();
        Map<UUID, PosUntypedItemsRules.Known> known = new HashMap<>();
        for (Object[] o : raw.stream().limit(PosUntypedItemsRules.MAX_ITEMS).toList()) {
            UUID id = (UUID) o[0];
            sold.add(new PosUntypedItemsRules.Sold(id, new BigDecimal(o[1].toString()), (Instant) o[2]));
            if (catalogueFacade != null) {
                catalogueFacade.findItemById(tenantId, id).ifPresent(c ->
                        known.put(id, new PosUntypedItemsRules.Known(id, c.name(), c.sku(), c.itemType())));
            }
        }
        List<UntypedItemsResponse.Line> lines = PosUntypedItemsRules.build(sold, known).stream()
                .map(l -> new UntypedItemsResponse.Line(l.itemId(), l.name(), l.sku(), l.kind().name(), l.qtySold(), l.lastSold()))
                .toList();
        List<String> notes = List.of(
                "POS counts an item with no type as stock (the catalogue's own default is PRODUCT). A service or other non-stock item with no type would wrongly take stock when sold.",
                "Fix the type in the Catalogue. This report changes nothing.",
                "Only items POS sold in the period are checked, not the whole catalogue.");
        return new UntypedItemsResponse(from, to, ZONE_SA.getId(), sold.size(), capped, lines, notes);
    }

    /** A closed shift needs asking about unless POS already holds a settled outcome that Accounting cannot contradict. */
    private boolean inLedger(TenantId tenantId, PosCashSession s) {
        var found = accountingFacade.findPostedEntry(tenantId, PostingKeys.of("pos", "session-closed", s.getId()));
        return found != null && found.isPresent() && found.get().isPosted();
    }

    private static boolean needsConfirming(String status) {
        return !PosPostingRules.POSTED.equals(status) && !PosPostingRules.NOT_DUE.equals(status) && !PosPostingRules.SKIPPED.equals(status);
    }

    private static PosLedgerReconRules.Row reconRow(Object[] o, boolean refund) {
        return new PosLedgerReconRules.Row((UUID) o[0], (String) o[1], ((Number) o[2]).longValue(),
                new BigDecimal(o[3].toString()), new BigDecimal(o[4].toString()), refund);
    }

    /** T6: takings by tax class for a date range. Read-only; sales less returns; days in South African time; at most 366 days. */
    @Transactional(readOnly = true)
    public TaxClassesResponse taxClasses(TenantId tenantId, java.time.LocalDate from, java.time.LocalDate to) {
        try {
            PosSalesByRules.checkRange(from, to);
        } catch (IllegalArgumentException e) {
            throw new BusinessException(e.getMessage());
        }
        Instant start = from.atStartOfDay(ZONE_SA).toInstant();
        Instant end   = to.plusDays(1).atStartOfDay(ZONE_SA).toInstant();
        PosTaxClassRules.Result r = PosTaxClassRules.merge(
                taxRows(transactionItemRepo.taxClassSales(tenantId, start, end)),
                taxRows(transactionItemRepo.taxClassRefunds(tenantId, start, end)));
        List<Object[]> tsRows = transactionRepo.taxTxnSales(tenantId, start, end);
        List<Object[]> trRows = transactionRepo.taxTxnRefunds(tenantId, start, end);
        Object[] ts = tsRows == null || tsRows.isEmpty() ? null : tsRows.get(0);
        Object[] tr = trRows == null || trRows.isEmpty() ? null : trRows.get(0);
        BigDecimal txnVat   = bd(ts, 0).subtract(bd(tr, 0));
        BigDecimal txnTotal = bd(ts, 1).subtract(bd(tr, 1));
        List<TaxClassesResponse.Line> lines = r.lines().stream().map(PosService::taxLine).toList();
        List<String> notes = List.of(
                "Sales less refunds, from the sold lines. A line sold before tax classes were recorded is under \"Not recorded\"; it is never guessed.",
                "A sale-level discount is held on the sale, not on its lines, so the lines can show more than was charged. The difference rows show the gap between the lines and the sales themselves.",
                "A business that is not registered for VAT shows its items under their catalogue class with no VAT charged. This is not a VAT return and not tax advice.");
        return new TaxClassesResponse(from, to, ZONE_SA.getId(), lines, taxLine(r.total()), txnVat, txnTotal,
                txnVat.subtract(r.total().vat()), txnTotal.subtract(r.total().gross()), notes);
    }

    private static List<PosTaxClassRules.Row> taxRows(List<Object[]> raw) {
        List<PosTaxClassRules.Row> out = new ArrayList<>();
        for (Object[] r : raw) out.add(new PosTaxClassRules.Row((String) r[0], (BigDecimal) r[1], (BigDecimal) r[2], (BigDecimal) r[3]));
        return out;
    }

    private static BigDecimal bd(Object[] row, int i) {
        return row == null || row.length <= i || row[i] == null ? BigDecimal.ZERO : (BigDecimal) row[i];
    }

    private static TaxClassesResponse.Line taxLine(PosTaxClassRules.Line l) {
        String label = switch (l.taxClass()) {
            case "STANDARD" -> "Standard-rated";
            case "ZERO_RATED" -> "Zero-rated";
            case "EXEMPT" -> "Exempt";
            case PosTaxClassRules.NOT_RECORDED -> "Not recorded";
            default -> "Total";
        };
        return new TaxClassesResponse.Line(l.taxClass(), label, l.net(), l.vat(), l.gross());
    }

    /** Margin per item for a date range (phase 2E). Read-only; sales less returns; days in South African time; at most 366 days. */
    @Transactional(readOnly = true)
    public MarginResponse margin(TenantId tenantId, java.time.LocalDate from, java.time.LocalDate to) {
        try {
            PosSalesByRules.checkRange(from, to);
        } catch (IllegalArgumentException e) {
            throw new BusinessException(e.getMessage());
        }
        Instant start = from.atStartOfDay(ZONE_SA).toInstant();
        Instant end   = to.plusDays(1).atStartOfDay(ZONE_SA).toInstant();
        List<PosMarginRules.Group> groups = PosMarginRules.merge(
                marginRows(transactionItemRepo.marginSales(tenantId, start, end)),
                marginRows(transactionItemRepo.marginRefunds(tenantId, start, end)));
        return new MarginResponse(from, to, ZONE_SA.getId(),
                groups.stream().map(PosService::marginLine).collect(Collectors.toList()),
                marginLine(PosMarginRules.totals(groups)));
    }

    private static List<PosMarginRules.Row> marginRows(List<Object[]> raw) {
        List<PosMarginRules.Row> out = new ArrayList<>();
        for (Object[] r : raw) {
            UUID id = (UUID) r[0];
            String name = (String) r[1];
            // open items (no catalogue entry) are grouped by the name typed at the till
            String key = id != null ? id.toString() : "NAME:" + (name == null ? "" : name);
            out.add(new PosMarginRules.Row(key, name, (BigDecimal) r[2], (BigDecimal) r[3], (BigDecimal) r[4], (BigDecimal) r[5]));
        }
        return out;
    }

    private static MarginResponse.Line marginLine(PosMarginRules.Group g) {
        return new MarginResponse.Line(g.key(), g.label(), g.qty(), g.revenue(), g.unknownCostRevenue(), g.cost(), g.margin(), g.marginPct());
    }

    private static List<PosSalesByRules.Row> tillRows(List<Object[]> raw, Map<UUID, String> names) {
        List<PosSalesByRules.Row> out = new ArrayList<>();
        for (Object[] r : raw) {
            UUID id = (UUID) r[0];
            String label = id == null ? "No till" : names.getOrDefault(id, "Till (removed)");
            out.add(new PosSalesByRules.Row(id == null ? "NONE" : id.toString(), label, ((Number) r[1]).longValue(), (BigDecimal) r[2], (BigDecimal) r[3]));
        }
        return out;
    }

    private static List<PosSalesByRules.Row> cashierRows(List<Object[]> raw) {
        List<PosSalesByRules.Row> out = new ArrayList<>();
        for (Object[] r : raw) {
            UUID id = (UUID) r[0];
            String name = (String) r[1];
            out.add(new PosSalesByRules.Row(id == null ? "NONE" : id.toString(),
                    name != null && !name.isBlank() ? name : (id == null ? "Not recorded" : "Unknown user"),
                    ((Number) r[2]).longValue(), (BigDecimal) r[3], (BigDecimal) r[4]));
        }
        return out;
    }

    private static SalesByResponse.Line salesLine(PosSalesByRules.Group g) {
        return new SalesByResponse.Line(g.key(), g.label(), g.salesCount(), g.salesTotal(), g.refundCount(), g.refundTotal(), g.netTotal(), g.netVat());
    }

    /**
     * Records a cash drop, paid-out or paid-in on an open session (phase 2B). Only when the business has switched it on.
     * Recorded in POS only; nothing is posted to the ledger. A mistake is put right with a new entry, never an edit.
     */
    @Transactional
    public CashMovementResponse recordCashMovement(TenantId tenantId, UUID sessionId, UUID userId, String userName,
                                                   CreateCashMovementRequest req) {
        if (cashMovementRepo == null || !posSettingsService.cashMovements(tenantId)) {
            throw new BusinessException("Cash drops and paid-outs are not switched on for this business");
        }
        if (req == null) throw new BusinessException("Say what kind of cash movement this is");
        PosCashSession session = cashSessionRepo.findByIdAndTenantId(sessionId, tenantId)
                .orElseThrow(() -> new NotFoundException("Cash session not found"));
        if (session.isClosed()) throw new BusinessException("Cash movements can only be recorded on an open session");

        PosCashMovementRules.Type type;
        BigDecimal amount;
        String reason;
        try {
            type   = PosCashMovementRules.Type.parse(req.type());
            amount = PosCashMovementRules.checkedAmount(req.amount());
            reason = PosCashMovementRules.checkedReason(type, req.reason());
        } catch (IllegalArgumentException | ArithmeticException e) {
            throw new BusinessException(e instanceof ArithmeticException ? "The amount can have at most two decimals" : e.getMessage());
        }
        String key = req.clientKey() == null || req.clientKey().isBlank() ? null : req.clientKey().trim();
        if (key != null && key.length() > 64) throw new BusinessException("The client key must be 64 characters or fewer");
        if (key != null) {
            Optional<PosCashMovement> again = cashMovementRepo.findByKey(tenantId, sessionId, key);
            if (again.isPresent()) return mapMovement(again.get());
        }
        BigDecimal after = expectedCashFor(tenantId, sessionId).add(PosCashMovementRules.signed(type, amount));
        if (PosCashMovementRules.drawerWouldGoNegative(session.getOpeningFloat(), after)) {
            throw new BusinessException("There is not that much cash in the drawer to take out");
        }
        PosCashMovement m = cashMovementRepo.save(PosCashMovement.create(tenantId, sessionId, session.getTillId(), type.name(),
                amount, reason, key, userId, userName));
        audit(tenantId, "POS_CASH_MOVEMENT", "POS_CASH_SESSION", sessionId,
                auditMap("number", session.getSessionNumber(), "type", type.name(), "amount", amount, "reason", reason));
        return mapMovement(m);
    }

    /**
     * G3b: cash taken for a gift card goes into the open drawer as a paid-in, so the cash-up expects it. It is not a sale: it is not revenue and
     * reaches no journal. Refuses when there is no open session. Does not need the cash drops setting. Returns the session id.
     */
    @Transactional
    public UUID recordCardSaleCash(TenantId tenantId, UUID userId, String userName, UUID tillId, boolean manager,
                                   BigDecimal amount, String reason, String clientKey) {
        if (cashMovementRepo == null) throw new BusinessException("Cash cannot be recorded here");
        PosCashSession session = resolveOpenSession(tenantId, tillId)
                .orElseThrow(() -> new BusinessException(noOpenSessionMessage(tenantId, tillId)));
        requireMayUse(session, userId, manager);
        if (cashMovementRepo.findByKey(tenantId, session.getId(), clientKey).isEmpty()) {
            cashMovementRepo.save(PosCashMovement.create(tenantId, session.getId(), session.getTillId(), PosCashMovementRules.Type.PAID_IN.name(),
                    amount, reason, clientKey, userId, userName));
        }
        return session.getId();
    }

    /**
     * POS-9b: cash that moves through the open drawer because of a layby (a payment in, or a refund or handover out). Same as
     * {@link #recordCardSaleCash}: refuses without an open shift, once per key. {@code type} is PAID_IN or PAID_OUT. Returns the session id.
     */
    @Transactional
    UUID recordLaybyCash(TenantId tenantId, UUID userId, String userName, UUID tillId, boolean manager,
                         String type, BigDecimal amount, String reason, String clientKey) {
        if (cashMovementRepo == null) throw new BusinessException("Cash cannot be recorded here");
        PosCashSession session = resolveOpenSession(tenantId, tillId)
                .orElseThrow(() -> new BusinessException(noOpenSessionMessage(tenantId, tillId)));
        requireMayUse(session, userId, manager);
        if (cashMovementRepo.findByKey(tenantId, session.getId(), clientKey).isEmpty()) {
            cashMovementRepo.save(PosCashMovement.create(tenantId, session.getId(), session.getTillId(), type,
                    amount, reason, clientKey, userId, userName));
        }
        return session.getId();
    }

    /** POS-9b: takes goods out of stock for a layby (checked first: a short item refuses). The movements name the layby. */
    @Transactional
    void holdStockForLayby(TenantId tenantId, List<PosStockPort.Line> lines, java.util.Map<UUID, String> names, UUID laybyId, String number, UUID userId) {
        PosStockPort port = stock(tenantId);
        PosStockPort.SalePlan plan = port.checkSale(tenantId, lines, id -> names.getOrDefault(id, "item"));
        port.issueSale(tenantId, plan, laybyId, number, userId);
    }

    /** POS-9b: puts a layby's goods back (cancelled, or about to be sold at collection). */
    @Transactional
    void releaseStockForLayby(TenantId tenantId, List<PosStockPort.Line> lines, UUID laybyId, String number, String reason, UUID userId) {
        stock(tenantId).returnForVoid(tenantId, lines, laybyId, number, reason, userId);
    }

    @Transactional(readOnly = true)
    public List<CashMovementResponse> getCashMovements(TenantId tenantId, UUID sessionId) {
        cashSessionRepo.findByIdAndTenantId(sessionId, tenantId).orElseThrow(() -> new NotFoundException("Cash session not found"));
        if (cashMovementRepo == null) return List.of();
        return cashMovementRepo.findBySession(tenantId, sessionId).stream().map(this::mapMovement).collect(Collectors.toList());
    }

    private CashMovementResponse mapMovement(PosCashMovement m) {
        return new CashMovementResponse(m.getId(), m.getSessionId(), m.getMovementType(), m.getAmount(), m.getReason(),
                m.getCreatedByName(), m.getCreatedAt());
    }

    /** A session laid out for checking: cash, sales and refunds, tenders from payment records, ledger status, and plain findings. Read-only. */
    @Transactional(readOnly = true)
    public ReconciliationResponse reconciliation(TenantId tenantId, UUID sessionId) {
        PosCashSession s = cashSessionRepo.findByIdAndTenantId(sessionId, tenantId)
                .orElseThrow(() -> new NotFoundException("Cash session not found"));
        boolean closed = s.isClosed();
        BigDecimal expectedNow = expectedCashFor(tenantId, sessionId);
        BigDecimal expected = closed ? s.getExpectedCash() : expectedNow;
        BigDecimal salesTotal   = transactionRepo.sumTotalSalesInclRefundedBySession(sessionId);
        BigDecimal refundsTotal = transactionRepo.sumRefundTotalBySession(sessionId);

        Map<String, long[]> counts = new TreeMap<>();
        Map<String, BigDecimal[]> sums = new TreeMap<>();
        if (paymentRepo != null) {
            for (Object[] r : paymentRepo.sumBySession(tenantId, sessionId)) {
                String method = (String) r[0];
                boolean refund = "REFUND".equals(r[1]);
                counts.computeIfAbsent(method, k -> new long[2])[refund ? 1 : 0] = ((Number) r[2]).longValue();
                sums.computeIfAbsent(method, k -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO})[refund ? 1 : 0] = (BigDecimal) r[3];
            }
        }
        List<ReconciliationResponse.Tender> tenders = new ArrayList<>();
        counts.forEach((m, c) -> {
            BigDecimal in = sums.get(m)[0], back = sums.get(m)[1];
            tenders.add(new ReconciliationResponse.Tender(m, c[0], in, c[1], back, in.subtract(back)));
        });
        boolean kept = !tenders.isEmpty();
        long without = kept ? transactionRepo.countSalesWithoutPaymentRecords(sessionId) : 0;
        long mismatch = kept ? transactionRepo.countSalesNotMatchingPaymentRecords(sessionId) : 0;

        List<String> findings = PosReconciliationRules.findings(closed, expected, closed ? s.getClosingFloat() : null,
                closed ? s.getCashVariance() : null, expectedNow, s.getJournalStatus(), s.getJournalError(), kept, without, mismatch);
        return new ReconciliationResponse(s.getId(), s.getSessionNumber(), s.getStatus(), tillName(s.getTillId()),
                s.getOpenedAt(), s.getClosedAt(),
                s.getOpeningFloat(), expected, closed ? s.getClosingFloat() : null, closed ? s.getCashVariance() : null,
                expectedNow, PosReconciliationRules.changedSinceClose(closed, s.getExpectedCash(), expectedNow),
                salesTotal, refundsTotal, salesTotal.subtract(refundsTotal),
                kept, tenders, without, mismatch, s.getJournalStatus(), s.getJournalError(), findings);
    }

    /**
     * What needs a manager's attention: closed sessions whose sales journal failed, and closed sessions with no record
     * of a posting attempt (for example the app stopped between closing and posting). Newest 50; read-only. The
     * second kind covers only sessions closed since this business's first recorded attempt, and not the last few
     * minutes. "Post again" is safe for both: one journal per session.
     */
    @Transactional(readOnly = true)
    public List<CashSessionResponse> sessionsNeedingAttention(TenantId tenantId) {
        List<PosCashSession> rows = new ArrayList<>();
        var failed = cashSessionRepo.findJournalFailed(tenantId, PageRequest.of(0, 50));
        if (failed != null) rows.addAll(failed.getContent());
        var never = cashSessionRepo.findJournalNeverAttempted(tenantId, Instant.now().minus(PosPostingRules.GRACE), PageRequest.of(0, 50));
        if (never != null) rows.addAll(never);
        Instant now = Instant.now();
        var pending = cashSessionRepo.findJournalPending(tenantId, now.minus(PosPostingRules.GRACE), PageRequest.of(0, 50));
        if (pending != null) rows.addAll(pending);
        return rows.stream()
                .filter(s -> PosPostingRules.needsAttention(s.getJournalStatus()) || PosPostingRules.neverAttempted(s.isClosed(), s.getJournalStatus())
                        || PosPostingRules.stalePending(s.getJournalStatus(), s.getClosedAt(), now))
                // A post retried from Accounting's own queue is already in the ledger: do not ask for it again.
                .filter(s -> accountingFacade == null || !inLedger(tenantId, s))
                .sorted(java.util.Comparator.comparing(PosCashSession::getClosedAt, java.util.Comparator.nullsLast(java.util.Comparator.reverseOrder())))
                .limit(50)
                .map(this::mapSession).collect(Collectors.toList());
    }

    /**
     * The sweep's work for one business (P4): tries again the shifts the owner's limit and spacing say are due. Safe to repeat: one
     * journal per shift, by key. A shift that has used its attempts is left for a person. Returns how many shifts were tried.
     */
    @Transactional
    public int autoRetryPostings(TenantId tenantId, Instant now) {
        PosSettingsService.AutoRetry rule = posSettingsService.autoRetry(tenantId);
        if (rule == null || !rule.on()) return 0;
        List<PosCashSession> candidates = new ArrayList<>();
        var failed = cashSessionRepo.findJournalFailed(tenantId, PageRequest.of(0, 50));
        if (failed != null) candidates.addAll(failed.getContent());
        var pending = cashSessionRepo.findJournalPending(tenantId, now.minus(PosPostingRules.GRACE), PageRequest.of(0, 50));
        if (pending != null) candidates.addAll(pending);
        int tried = 0;
        for (PosCashSession s : candidates) {
            if (!s.isClosed() || !tenantId.equals(s.getTenantId())) continue;
            if (!PosRetryRules.due(s.getJournalStatus(), s.getClosedAt(), s.getJournalAttemptedAt(), s.getJournalAttempts(), rule.maxAttempts(), rule.gapMinutes(), now)) continue;
            postSessionSalesJournal(tenantId, s);
            audit(tenantId, "POS_JOURNAL_AUTO_RETRIED", "POS_CASH_SESSION", s.getId(), auditMap("number", s.getSessionNumber(), "outcome", s.getJournalStatus()));
            tried++;
        }
        return tried;
    }

    /** Posts a closed session's journal again, for example after a missing account was added. Safe to repeat: one journal per session. */
    @Transactional
    public CashSessionResponse repostSessionJournal(TenantId tenantId, UUID sessionId) {
        PosCashSession session = cashSessionRepo.findByIdAndTenantId(sessionId, tenantId)
                .orElseThrow(() -> new NotFoundException("Cash session not found"));
        if (!session.isClosed()) {
            throw new BusinessException("Only a closed session can be posted to the ledger");
        }
        postSessionSalesJournal(tenantId, session);
        postCashMovesJournal(tenantId, session);
        audit(tenantId, "POS_JOURNAL_REPOSTED", "POS_CASH_SESSION", sessionId, auditMap("number", session.getSessionNumber()));
        return mapSession(session);
    }

    private UUID findAccountingAccountByCode(TenantId tenantId, String code) {
        return accountingFacade.getAccounts(tenantId).stream()
                .filter(a -> code.equals(a.accountCode()))
                .map(a -> a.id())
                .findFirst()
                .orElse(null);
    }

    private void evaluateCashVariance(TenantId tenantId, PosCashSession session, String closedByName) {
        if (session.getCashVariance().compareTo(BigDecimal.ZERO) == 0) return;

        PosSettings settings = posSettingsService.getOrCreate(tenantId);
        BigDecimal variance = session.getCashVariance().abs();
        BigDecimal expected = session.getOpeningFloat().add(session.getExpectedCash());

        BigDecimal pctFloor = expected.compareTo(BigDecimal.ZERO) > 0
                ? expected.multiply(settings.getCashVarianceTolerancePct()) : BigDecimal.ZERO;
        BigDecimal noAlertCeiling = settings.getCashVarianceToleranceAmount().max(pctFloor);
        if (variance.compareTo(noAlertCeiling) <= 0) return; // within tolerance — till-counting noise

        BigDecimal pctCritical = expected.compareTo(BigDecimal.ZERO) > 0
                ? expected.multiply(settings.getCashVarianceCriticalPct()) : BigDecimal.ZERO;
        BigDecimal criticalFloor = settings.getCashVarianceCriticalAmount().max(pctCritical);
        NotificationSeverity severity = variance.compareTo(criticalFloor) > 0
                ? NotificationSeverity.CRITICAL : NotificationSeverity.WARNING;

        notifyCashVariance(tenantId, session, closedByName, severity);
    }

    private void notifyCashVariance(TenantId tenantId, PosCashSession session, String closedByName,
                                    NotificationSeverity severity) {
        List<Recipient> recipients = tenantAdminRecipients.resolveTenantAdmins(tenantId);
        if (recipients.isEmpty()) return;
        BigDecimal variance = session.getCashVariance();
        boolean isShort = variance.compareTo(BigDecimal.ZERO) < 0;
        notificationService.send(NotificationRequest.builder()
                .tenantId(tenantId)
                .type(NotificationType.CASH_UP_VARIANCE)
                .severity(severity)
                .title((severity == NotificationSeverity.CRITICAL ? "Large cash-up variance: " : "Cash-up variance: ")
                        + session.getSessionNumber())
                .message(session.getSessionNumber() + " closed " + (isShort ? "short" : "over")
                        + " by R" + variance.abs().stripTrailingZeros().toPlainString()
                        + " (closed by " + closedByName + ").")
                .actionUrl("/pos/cash-sessions/" + session.getId())
                .sourceModule("pos")
                .sourceEntityId(session.getId().toString())
                .recipients(recipients)
                .build());
    }

    private void notifyLowStock(TenantId tenantId, PosStockItem stockItem) {
        List<Recipient> recipients = tenantAdminRecipients.resolveTenantAdmins(tenantId);
        if (recipients.isEmpty()) return;
        String itemName = getCatalogueItemName(tenantId, stockItem.getCatalogueItemId());
        notificationService.send(NotificationRequest.builder()
                .tenantId(tenantId)
                .type(NotificationType.STOCK_LOW)
                .title("Low stock: " + itemName)
                .message(itemName + " is now at "
                        + stockItem.getQtyOnHand().stripTrailingZeros().toPlainString()
                        + " on hand (reorder level: "
                        + stockItem.getReorderLevel().stripTrailingZeros().toPlainString()
                        + "). Consider raising a purchase order.")
                .actionUrl("/pos/stock")
                .sourceModule("pos")
                .sourceEntityId(stockItem.getId().toString())
                .recipients(recipients)
                .build());
    }

    // FIX: backlog 10.2 — the old 3-arg notifyCashVariance(tenantId,
    // session, closedByName) overload (no severity, unconditional) was
    // removed entirely along with its only call site in
    // closeCashSession() — see that method's own comment. Only the
    // 4-arg, tolerance-aware version below remains, called exclusively
    // from evaluateCashVariance().

    // FIX: was calling isVatExempt() via reflection on CatalogueItem — confirmed
    // that method genuinely doesn't exist on the real entity (CatalogueItem.java
    // has no vatExempt field at all). Every call threw, every throw was silently
    // caught, and the catch block always returned the standard rate — every item
    // was charged 15% on every sale, unconditionally, regardless of any actual
    // exemption.
    //
    // CORRECTION from an earlier version of this fix: CatalogueItem doesn't need
    // a new vatExempt boolean added to it at all. It already has a fully-wired
    // per-item `vatRate` field (BigDecimal, defaults to 15.00, settable via the
    // existing PUT /catalogue/items/{id} endpoint) — an item that should be
    // VAT-exempt is simply one with vatRate = 0.00 already set on it. The
    // `vat_exempt` boolean column POS's own V55 migration added to
    // catalogue_items looks like an unfinished, redundant second mechanism that
    // was never actually wired into the entity — this uses the one that already
    // works instead of finishing the one that doesn't.
    /**
     * T2b: whether entered prices are VAT-inclusive shelf prices (the business's setting; off unless switched on). A sale keeps the
     * mode it was sold in on its lines, so changing the setting later never changes how an old sale is refunded.
     */
    private boolean pricesIncludeVat(TenantId tenantId) {
        return posSettingsService != null && posSettingsService.pricesIncludeVat(tenantId);
    }

    /** One sold line priced in the way the business prices: exclusive (the old way) or from a VAT-inclusive shelf price. */
    private static PosTransactionItem buildLine(UUID transactionId, TenantId tenantId, UUID catalogueItemId, String itemName, String sku,
                                                BigDecimal qty, BigDecimal unitPrice, BigDecimal vatRate, BigDecimal discountPct,
                                                boolean inclusive) {
        if (!inclusive) {
            return PosTransactionItem.create(transactionId, tenantId.getValue(), catalogueItemId, itemName, sku, qty, unitPrice, vatRate, discountPct);
        }
        PosInclusiveRules.Line l = PosInclusiveRules.line(unitPrice, qty, discountPct, vatRate);
        return PosTransactionItem.createInclusive(transactionId, tenantId.getValue(), catalogueItemId, itemName, sku,
                qty, unitPrice, vatRate, discountPct, l.discountAmount(), l.vat(), l.gross());
    }

    /** T3: prices a cart exactly as a sale would, and saves nothing. Read-only. */
    @Transactional(readOnly = true)
    public PriceCartResponse priceCart(TenantId tenantId, PriceCartRequest req) {
        List<PosTransactionItem> items = new ArrayList<>();
        List<PosPromotionRules.Promo> promos = runningPromotions(tenantId);
        LocalDate promoDay = LocalDate.now(ZONE_SA);
        for (ProcessSaleRequest.SaleLineItem line : req.items()) {
            String problem = PosPricingRules.lineProblem(line.qty(), line.unitPrice(), line.discountPct());
            if (problem != null) throw new BusinessException(problem);
            BigDecimal linePct = PosPromotionRules.effectivePct(line.discountPct(), PosPromotionRules.best(promos, line.catalogueItemId(), line.qty(), promoDay));
            items.add(buildLine(null, tenantId, line.catalogueItemId(),
                    resolveItemName(tenantId, line.catalogueItemId(), line.itemName()), null,
                    line.qty(), line.unitPrice(), resolveVatRate(tenantId, line.catalogueItemId(), line.taxClass()), linePct,
                    pricesIncludeVat(tenantId)));
        }
        PosPricingRules.Totals t = PosPricingRules.totals(items, req.transactionDiscountPct());
        List<PriceCartResponse.Line> lines = items.stream().map(i -> new PriceCartResponse.Line(i.getCatalogueItemId(), i.getItemName(),
                i.getQty(), i.getUnitPrice(), i.getDiscountPct(), i.getDiscountAmount(), i.getVatRate(), i.getVatAmount(), i.getLineTotal())).toList();
        return new PriceCartResponse(lines, t.subtotal(), t.discount(), t.vat(), t.total(),
                PosPricingRules.vatLabel(items.stream().map(PosTransactionItem::getVatRate).toList()));
    }

    /** The class a sold line is recorded under: a catalogue item's own class, or the one chosen for a custom item (standard if none). */
    private String taxClassName(TenantId tenantId, UUID catalogueItemId, String chosenClass) {
        if (catalogueItemId == null) {
            try {
                return PosVatRules.customClass(chosenClass).name();
            } catch (IllegalArgumentException e) {
                throw new BusinessException(e.getMessage());
            }
        }
        return catalogueFacade.findItemById(tenantId, catalogueItemId)
                .map(i -> PosVatRules.classOf(i.vatRate(), i.vatExempt()).name())
                .orElse(null);   // an item that cannot be found is not guessed
    }

    /** A custom item may carry the class the cashier chose; zero-rated and exempt charge no VAT. A catalogue item's own class is never overridden. */
    private BigDecimal resolveVatRate(TenantId tenantId, UUID catalogueItemId, String chosenClass) {
        if (catalogueItemId == null) {
            PosVatRules.ItemClass cls;
            try {
                cls = PosVatRules.customClass(chosenClass);
            } catch (IllegalArgumentException e) {
                throw new BusinessException(e.getMessage());
            }
            if (cls != PosVatRules.ItemClass.STANDARD) return BigDecimal.ZERO.setScale(2);
        }
        return resolveVatRate(tenantId, catalogueItemId);
    }

    private BigDecimal resolveVatRate(TenantId tenantId, UUID catalogueItemId) {
        // T1 (off by default): follow the company's VAT setting from Invoicing, so a business that is not registered charges no VAT.
        if (invoicingFacade != null && posSettingsService != null && posSettingsService.useCompanyVat(tenantId)) {
            var treatment = invoicingFacade.vatTreatment(tenantId, LocalDate.now(ZONE_SA));
            PosVatRules.ItemClass cls = PosVatRules.ItemClass.STANDARD;
            if (catalogueItemId != null) {
                cls = catalogueFacade.findItemById(tenantId, catalogueItemId)
                        .map(i -> PosVatRules.classOf(i.vatRate(), i.vatExempt())).orElse(PosVatRules.ItemClass.STANDARD);
            }
            return PosVatRules.rate(treatment.registered(), treatment.ratePercent(), cls);
        }
        if (catalogueItemId == null) return vatRateProvider.ratePercent();
        return catalogueFacade.findItemById(tenantId, catalogueItemId)
                .map(item -> item.vatRate() != null ? item.vatRate() : vatRateProvider.ratePercent())
                .orElse(vatRateProvider.ratePercent());
    }

    private String resolveItemName(TenantId tenantId, UUID catalogueItemId, String fallback) {
        if (catalogueItemId == null) return fallback != null ? fallback : "Custom Item";
        return catalogueFacade.findItemById(tenantId, catalogueItemId)
                .map(CatalogueItemSummary::name)
                .orElse(fallback != null ? fallback : "Unknown Item");
    }

    /**
     * CatalogueItem has no sku field — confirmed against the real entity,
     * not assumed. The reflection this replaced was calling a getSku()
     * method that doesn't exist, so this method has always returned null
     * for every call; the catch-and-return-null just hid that silently.
     * Returning null directly here isn't a regression — it's the same
     * observable behavior, now honest about why. If SKU support is
     * genuinely wanted for POS, that's a real feature (add the field to
     * CatalogueItem, expose it on CatalogueItemSummary, then this method
     * gets a real implementation) — not something to fake here.
     */
    private String resolveItemSku(TenantId tenantId, UUID catalogueItemId) {
        return null;
    }

    private String getCatalogueItemName(TenantId tenantId, UUID catalogueItemId) {
        return resolveItemName(tenantId, catalogueItemId, "item " + catalogueItemId);
    }

    /**
     * Quantity of one original sale line already returned. Refund lines made since V1321 point at the sale line
     * they return (originalItemId). Older refund lines have no link and are matched the old way, by catalogue item.
     * Phase 1A-6: custom (open) items are now counted too; before, a custom line could be refunded again and again.
     */
    /** Quantity, gross and VAT already refunded on one sold line, from the earlier refund lines saved against it. */
    private BigDecimal[] earlierRefundedOfLine(TenantId tenantId, UUID originalTxnId, PosTransactionItem orig) {
        BigDecimal qty = BigDecimal.ZERO, gross = BigDecimal.ZERO, vat = BigDecimal.ZERO;
        for (PosTransaction refTxn : transactionRepo.findByOriginalTransactionIdAndTenantId(originalTxnId, tenantId)) {
            if (!refTxn.isCompleted()) continue;
            for (PosTransactionItem i : transactionItemRepo.findByTransactionId(refTxn.getId())) {
                if (orig.getId().equals(i.getOriginalItemId())) {
                    qty = qty.add(i.getQty()); gross = gross.add(i.getLineTotal()); vat = vat.add(i.getVatAmount());
                }
            }
        }
        return new BigDecimal[]{qty, gross, vat};
    }

    private BigDecimal getAlreadyRefundedQty(TenantId tenantId, UUID originalTxnId, UUID itemId) {
        UUID origCatalogueId = transactionItemRepo.findByTransactionId(originalTxnId).stream()
                .filter(oi -> oi.getId().equals(itemId)).map(PosTransactionItem::getCatalogueItemId)
                .filter(java.util.Objects::nonNull).findFirst().orElse(null);
        return transactionRepo.findByOriginalTransactionIdAndTenantId(originalTxnId, tenantId)
                .stream()
                .flatMap(refTxn -> transactionItemRepo.findByTransactionId(refTxn.getId()).stream())
                .filter(i -> PosRefundRules.refundLineMatches(i.getOriginalItemId(), i.getCatalogueItemId(), itemId, origCatalogueId))
                .map(PosTransactionItem::getQty)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private String serialiseSplitPayments(List<SplitPaymentLine> splits) {
        if (splits == null || splits.isEmpty()) return null;
        try {
            return objectMapper.writeValueAsString(splits);
        } catch (JsonProcessingException e) {
            log.warn("[POS] Failed to serialise split payments", e);
            return null;
        }
    }

    private List<SplitPaymentLine> deserialiseSplitPayments(String json) {
        if (json == null || json.isBlank()) return List.of();
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception e) {
            return List.of();
        }
    }

    private String buildHtmlReceipt(PosTransaction txn, List<PosTransactionItem> items,
                                    String tenantName, String tenantAddress,
                                    String tenantPhone, String vatNumber) {
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("dd MMM yyyy HH:mm")
                .withZone(ZONE_SA);

        StringBuilder sb = new StringBuilder();
        sb.append("<html><body style='font-family:monospace;max-width:300px;margin:0 auto'>");
        sb.append("<div style='text-align:center'><strong>").append(tenantName).append("</strong><br/>");
        // NEW: previously never rendered at all, regardless of whether real
        // data existed — conditionally shown now so this is ready the
        // moment tenantAddress/tenantPhone get wired to a real source.
        if (tenantAddress != null && !tenantAddress.isBlank()) sb.append(tenantAddress).append("<br/>");
        if (tenantPhone != null && !tenantPhone.isBlank()) sb.append("Tel: ").append(tenantPhone).append("<br/>");
        if (vatNumber != null) sb.append("VAT: ").append(vatNumber).append("<br/>");
        sb.append("</div><hr/>");
        sb.append("<div>TXN: ").append(txn.getTransactionNumber()).append("<br/>");
        sb.append("Date: ").append(fmt.format(txn.getCreatedAt())).append("<br/>");
        if (txn.getServedByName() != null) sb.append("Cashier: ").append(txn.getServedByName()).append("<br/>");
        if (txn.getCustomerName() != null) sb.append("Customer: ").append(txn.getCustomerName()).append("<br/>");
        sb.append("</div><hr/>");
        sb.append("<table width='100%'>");
        for (PosTransactionItem item : items) {
            sb.append("<tr><td>").append(item.getItemName()).append("</td>");
            sb.append("<td align='right'>").append(item.getQty()).append(" x ").append(item.getUnitPrice()).append("</td>");
            sb.append("<td align='right'>R ").append(item.getLineTotal()).append("</td></tr>");
        }
        sb.append("</table>");
        if (items.stream().anyMatch(PosTransactionItem::isPriceIncludesVat)) sb.append("<div style='font-size:11px'>Prices include VAT.</div>");
        sb.append("<hr/>");
        sb.append("<table width='100%'>");
        sb.append("<tr><td>Subtotal</td><td align='right'>R ").append(txn.getSubtotal()).append("</td></tr>");
        if (txn.getDiscountAmount().compareTo(BigDecimal.ZERO) > 0) {
            sb.append("<tr><td>Discount</td><td align='right'>- R ").append(txn.getDiscountAmount()).append("</td></tr>");
        }

        // FIX: was hardcoded "VAT (15%)" — no longer accurate now that VAT is
        // resolved per catalogue item (see resolveVatRate()); a cart mixing
        // standard-rated and VAT-exempt items has a blended effective rate
        // that isn't 15%, so labelling it as a fixed percentage is actively
        // misleading. Just "VAT" with the real computed amount instead.
        sb.append("<tr><td>VAT</td><td align='right'>R ").append(txn.getVatAmount()).append("</td></tr>");
        sb.append("<tr><td><strong>TOTAL</strong></td><td align='right'><strong>R ")
                .append(txn.getTotalAmount()).append("</strong></td></tr>");
        if (txn.isCashPayment() && txn.getAmountTendered() != null) {
            sb.append("<tr><td>Cash</td><td align='right'>R ").append(txn.getAmountTendered()).append("</td></tr>");
            sb.append("<tr><td>Change</td><td align='right'>R ").append(txn.getChangeGiven()).append("</td></tr>");
        }
        sb.append("</table><hr/>");
        sb.append("<div style='text-align:center'>Thank you for your business!</div>");
        sb.append("</body></html>");
        return sb.toString();
    }

    // Same jdbc-lookup pattern already proven correct elsewhere in this
    // codebase (Creative/Marketing services use the identical approach).
    /** name/phone/vatNumber/address (already formatted to a single display line, or null) */
    private record TenantProfile(String name, String phone, String vatNumber, String address) {}

    /** The business's name, address line and phone, for slips other than the sale receipt (G8). Never null; address and phone may be null. */
    String[] businessHeader(TenantId tenantId) {
        TenantProfile p = fetchTenantProfile(tenantId);
        return new String[]{p.name(), p.address(), p.phone()};
    }

    // Pulls the real company details set up for PDF invoice generation
    // (V9__tenant_company_details.sql) — the receipt now shows the same
    // business identity the Invoicing module's PDFs already use, rather
    // than duplicating a separate, incomplete lookup.
    private TenantProfile fetchTenantProfile(TenantId tenantId) {
        try {
            java.util.Map<String, Object> row = jdbc.queryForMap(
                    "SELECT name, phone, vat_number, address::text AS address FROM tenants WHERE id = ?",
                    tenantId.getValue());
            String name      = (String) row.get("name");
            String phone     = (String) row.get("phone");
            String vatNumber = (String) row.get("vat_number");
            String address   = formatAddress((String) row.get("address"));
            return new TenantProfile(name != null ? name : "Your Business", phone, vatNumber, address);
        } catch (Exception e) {
            return new TenantProfile("Your Business", null, null, null);
        }
    }

    // address is JSONB — {street, suburb, city, province, postalCode}, the
    // same shape CRM customer addresses already use — flattened into one
    // display-friendly line, skipping any parts that weren't filled in.
    private String formatAddress(String addressJson) {
        if (addressJson == null || addressJson.isBlank()) return null;
        try {
            java.util.Map<String, String> addr = objectMapper.readValue(
                    addressJson, new TypeReference<java.util.Map<String, String>>() {});
            return java.util.stream.Stream.of(
                            addr.get("street"), addr.get("suburb"), addr.get("city"),
                            addr.get("province"), addr.get("postalCode"))
                    .filter(s -> s != null && !s.isBlank())
                    .collect(java.util.stream.Collectors.joining(", "));
        } catch (Exception e) {
            return null;
        }
    }

    // ── Mappers ───────────────────────────────────────────────────────────────

    private CashSessionResponse mapSession(PosCashSession s) {
        return new CashSessionResponse(
                s.getId(), s.getSessionNumber(),
                s.getOpenedBy(), s.getOpenedByName(),
                s.getClosedBy(), s.getClosedByName(),
                s.getOpeningFloat(), s.getClosingFloat(),
                s.getExpectedCash(), s.getCashVariance(),
                s.getTotalSales(), s.getTransactionCount(),
                s.getStatus(), s.getNotes(),
                s.getOpenedAt(), s.getClosedAt(),
                s.getTillId(), tillName(s.getTillId()),
                s.getJournalStatus(), s.getJournalError());
    }

    // FIX (found while assembling this file for the Z-report fix, not part
    // of the original ask — HandyFlow BOS Discovery doc, Section 68): this
    // previously chained TWO .map() calls where the first already produced
    // the final BigDecimal (CatalogueItemSummary::defaultPrice), then the
    // second tried to reflectively call getDefaultPrice() ON THAT
    // BigDecimal — which has no such method, so it always threw and always
    // fell through to BigDecimal.ZERO. Every stock item's selling price on
    // this list has been showing R0.00 regardless of the real catalogue
    // price. This looks like leftover reflection code from before the
    // CatalogueFacade fix (see that class's own Javadoc) was applied — the
    // correct line was added on top of it, but the broken original was
    // never deleted. Removed the dead second .map() entirely; the first
    // one was already correct and sufficient on its own.
    private StockItemResponse mapStockItem(TenantId tenantId, PosStockItem s) {
        String itemName = resolveItemName(tenantId, s.getCatalogueItemId(), "Unknown");
        String sku      = resolveItemSku(tenantId, s.getCatalogueItemId());
        String barcode  = null; // resolve from catalogue if needed

        // Selling price comes from catalogue default_price
        BigDecimal sellingPrice = catalogueFacade.findItemById(tenantId, s.getCatalogueItemId())
                .map(CatalogueItemSummary::defaultPrice)
                .orElse(BigDecimal.ZERO);

        return new StockItemResponse(
                s.getId(), s.getCatalogueItemId(),
                itemName, sku, barcode,
                s.getQtyOnHand(), s.getQtyReserved(), s.getAvailableQty(),
                s.getReorderLevel(), s.getReorderQty(),
                s.getCostPrice(), sellingPrice,
                s.getLocation(), s.isLowStock(), s.getUpdatedAt());
    }

    private StockAdjustmentResponse mapAdjustment(TenantId tenantId,
                                                  PosStockAdjustment adj,
                                                  List<PosStockAdjustmentItem> lines) {
        List<StockAdjustmentResponse.AdjustmentLineResponse> lineResponses = lines.stream().map(l -> {
            String itemName = stockItemRepo.findByIdAndTenantId(l.getStockItemId(), tenantId)
                    .map(s -> resolveItemName(tenantId, s.getCatalogueItemId(), "Unknown"))
                    .orElse("Unknown");
            return new StockAdjustmentResponse.AdjustmentLineResponse(
                    l.getId(), l.getStockItemId(), itemName,
                    l.getQtySystem(), l.getQtyActual(), l.getQtyDifference());
        }).toList();

        return new StockAdjustmentResponse(
                adj.getId(), adj.getAdjustmentNumber(), adj.getReason(), adj.getNotes(),
                adj.getStatus(), lineResponses,
                adj.getCreatedBy(), adj.getAppliedBy(),
                adj.getCreatedAt(), adj.getAppliedAt());
    }

    // NEW: was missing entirely from the file assembled in Section 69 —
    // called throughout (processSale, processRefund, getTransactions,
    // getTransaction, voidTransaction) but never once appeared in any
    // source retrieved that session. Added here from the real method body,
    // not reconstructed.
    private TransactionResponse mapTransaction(PosTransaction t, List<PosTransactionItem> items) {
        List<TransactionItemResponse> itemResponses = items.stream().map(i ->
                new TransactionItemResponse(
                        i.getId(), i.getCatalogueItemId(), i.getItemName(), i.getSku(),
                        i.getQty(), i.getUnitPrice(), i.getVatRate(), i.getVatAmount(),
                        i.getDiscountPct(), i.getDiscountAmount(), i.getLineTotal())
        ).toList();
        List<SplitPaymentLine> splitPayments = deserialiseSplitPayments(t.getSplitPaymentsJson());
        return new TransactionResponse(
                t.getId(), t.getTransactionNumber(),
                t.getCustomerId(), t.getCustomerName(),
                t.getSubtotal(), t.getVatAmount(), t.getDiscountAmount(), t.getTotalAmount(),
                t.getPaymentMethod(), t.getAmountTendered(), t.getChangeGiven(),
                t.getPaymentRef(), splitPayments,
                t.getStatus(), t.getVoidedReason(),
                t.getOriginalTransactionId(), t.getRefundReason(),
                t.getCashSessionId(), null,
                t.getServedBy(), t.getServedByName(),
                itemResponses, t.getCreatedAt());
    }

    // NEW: same situation as mapTransaction() above — called throughout
    // (getPurchaseOrders, createPurchaseOrder, receiveStock) but was
    // missing from the assembled file. Added from the real method body.
    private PurchaseOrderResponse mapPurchaseOrder(PosPurchaseOrder po,
                                                   List<PosPurchaseOrderItem> items) {
        List<PurchaseOrderItemResponse> itemResponses = items.stream().map(i ->
                new PurchaseOrderItemResponse(
                        i.getId(), i.getCatalogueItemId(), i.getItemName(),
                        i.getQtyOrdered(), i.getQtyReceived(),
                        i.getUnitCost(), i.getVatRate(), i.getLineTotal(),
                        i.isFullyReceived())
        ).toList();
        return new PurchaseOrderResponse(
                po.getId(), po.getOrderNumber(),
                po.getSupplierId(), po.getSupplierName(),
                po.getStatus(), po.getOrderDate(),
                po.getExpectedDate(), po.getReceivedDate(),
                po.getSubtotal(), po.getVatAmount(), po.getTotalAmount(),
                po.getNotes(), itemResponses, po.getCreatedAt());
    }

    /** O3: the VAT rate and tax class a sale of this catalogue item would use right now, exactly as the till's own pricing finds them. */
    public record VatInfo(BigDecimal rate, String taxClass) {}

    @Transactional(readOnly = true)
    public VatInfo vatInfoFor(TenantId tenantId, UUID catalogueItemId) {
        return new VatInfo(resolveVatRate(tenantId, catalogueItemId), taxClassName(tenantId, catalogueItemId, null));
    }

    /** O3: whether this business's shelf prices already include VAT. */
    public boolean pricesIncludeVatFor(TenantId tenantId) { return pricesIncludeVat(tenantId); }

}
