package za.co.handyflow.platform.warehousing.application.internal;

import za.co.handyflow.platform.shared.InvoiceVat;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.accounting.application.AccountingFacade;
import za.co.handyflow.platform.accounting.application.InvoicePayments;
import za.co.handyflow.platform.accounting.application.PostingKeys;
import za.co.handyflow.platform.accounting.dto.AccountResponse;
import za.co.handyflow.platform.accounting.dto.CreateJournalEntryRequest;
import za.co.handyflow.platform.accounting.dto.JournalEntryResponse;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.SeparationOfDutiesChecker;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.warehousing.domain.model.WhseBillingInvoice;
import za.co.handyflow.platform.warehousing.domain.model.WhseClient;
import za.co.handyflow.platform.warehousing.domain.model.WhseInboundShipmentLine;
import za.co.handyflow.platform.warehousing.domain.model.WhseInventory;
import za.co.handyflow.platform.warehousing.domain.model.WhseItem;
import za.co.handyflow.platform.warehousing.domain.model.WhseOutboundOrder;
import za.co.handyflow.platform.warehousing.domain.model.WhseOutboundOrderLine;
import za.co.handyflow.platform.warehousing.domain.model.WhseProfile;
import za.co.handyflow.platform.warehousing.domain.model.WhseStorageAccrual;
import za.co.handyflow.platform.warehousing.domain.repository.WhseStorageAccrualRepository;
import za.co.handyflow.platform.warehousing.domain.repository.WhseBillingInvoiceRepository;
import za.co.handyflow.platform.warehousing.domain.repository.WhseInboundShipmentLineRepository;
import za.co.handyflow.platform.warehousing.domain.repository.WhseInventoryRepository;
import za.co.handyflow.platform.warehousing.domain.repository.WhseItemRepository;
import za.co.handyflow.platform.warehousing.domain.repository.WhseOutboundOrderLineRepository;
import za.co.handyflow.platform.warehousing.domain.repository.WhseOutboundOrderRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * The centerpiece of this module — the only thing that posts to the real
 * chart of accounts (mirrors CollAgencyCommissionInvoice's role exactly,
 * see WhseBillingInvoice's own Javadoc).
 * <p>
 * <b>*** DELIBERATE SIMPLIFICATIONS — flagged, not silently guessed ***</b>
 * <ul>
 *   <li><b>Update (V601): storage is now billed from daily accruals (WhseStorageAccrualService); the snapshot below is only the
 *   fallback for a period that has no accruals.</b> Original note: storage billing is a point-in-time snapshot, not true
 *   daily-accrual proration.</b> A real 3PL typically bills storage on
 *   either (a) a daily average of qtyOnHand across the period, or (b) a
 *   fixed snapshot taken on a specific day (e.g. "stock as at the last day
 *   of the month"). This implementation takes option (b) — qtyOnHand AT
 *   INVOICE-GENERATION TIME — multiplied by the resolved rate and prorated
 *   by (days in period / 30). This means a client who received a large
 *   shipment and shipped it all out again within the same period would be
 *   billed for whatever happened to be on hand at the moment
 *   generateInvoice() runs, not their true average holding. Building daily-
 *   accrual proration would need a new time-series/snapshot table this
 *   first pass doesn't have — this was a scope call, not something to
 *   silently pretend is accurate.</li>
 *   <li><b>Handling fees are computed by scanning shipments/orders
 *   touched since the last invoice's periodEnd</b>, not from a dedicated
 *   billable-events ledger. findReceivedForClientSince() filters by the
 *   shipment header's updatedAt, which is an approximation: if a
 *   multi-line shipment had one line received in the previous billing
 *   period and another line received in this one, the header's updatedAt
 *   only reflects the most recent touch, and the query could (rarely)
 *   include a line that was already substantially billed. This is a real
 *   edge case, not resolved here — flagged for the same reason the storage
 *   snapshot approach is flagged.</li>
 *   <li><b>VAT is left at zero</b> — same open question as
 *   CollAgencyCommissionInvoice's own vatAmount: this session should not
 *   guess a South African VAT treatment for a 3PL's storage/handling fees
 *   without confirmation. See module status doc.</li>
 *   <li><b>A missing rate does not block the whole invoice.</b> If no
 *   storage/receiving/pick/pack rate resolves for a given item or client
 *   (none set at item level, client level, or profile default), that
 *   fee component contributes R0 and a warning is logged — the invoice
 *   still generates for everything that DOES have a rate. This mirrors
 *   this codebase's established "skip and log, don't fail the whole
 *   operation over one missing config value" convention (see the GL
 *   account-lookup pattern in postBillingRevenueJournal below), rather
 *   than throwing and blocking billing for an entire client over one
 *   unconfigured item.</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WhseBillingService {

    /** Optional so the service can be built without it; Spring injects it. Without it the minimum is pro-rated by calendar days (the standard). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private WhseBillingDayService billingDays;

    private static final String AR_ACCOUNT_CODE = "1100";      // Accounts Receivable
    private static final String REVENUE_ACCOUNT_CODE = "4000"; // Revenue/Sales
    private static final String VAT_ACCOUNT_CODE = "2100";     // VAT Output
    private static final BigDecimal DAYS_PER_MONTH = new BigDecimal("30"); // flagged simplification, see class Javadoc

    private final WhseBillingInvoiceRepository invoiceRepository;
    private final WhseInventoryRepository inventoryRepository;
    private final WhseStorageAccrualRepository accrualRepository;
    private final WhseItemRepository itemRepository;
    private final WhseInboundShipmentLineRepository shipmentLineRepository;
    private final WhseOutboundOrderRepository outboundOrderRepository;
    private final WhseOutboundOrderLineRepository outboundOrderLineRepository;
    private final WhseClientService clientService;
    private final WhseProfileService profileService;
    private final WhseNumberGenerator numberGenerator;
    private final AccountingFacade accountingFacade;

    // Module seam step 2 (SEAM-02): skip ledger postings for a tenant without Accounting once handyflow.seams.skip
    // includes "accounting". Not final, so the constructor (and tests that call it) are unchanged.
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.billing.Seams seams;
    /** Optional so the service can be built without it; Spring injects it. Without it every client keeps the handling estimate. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private WhseActivityInvoiceService activityInvoicing;
    private final SeparationOfDutiesChecker duties;
    private final InvoiceVat vat;
    private final InvoicePayments payments;
    private final WhseTariffService tariffService;
    private final za.co.handyflow.platform.warehousing.domain.repository.WhseLocationAccrualRepository locationAccrualRepository;

    public static final String APPROVE_PERMISSION = "WAREHOUSING_BILLING_APPROVE";

    public WhseBillingInvoice generateInvoice(TenantId tenantId, UUID clientId, LocalDate periodEnd) {
        return generateInvoice(tenantId, clientId, periodEnd, null, null);
    }

    /**
     * Prepares the invoice. It stays DRAFT (nothing is posted to the ledger) until a second person approves it with
     * {@link #approveInvoice}; the accrual days it covers are reserved meanwhile.
     */
    @Transactional
    public WhseBillingInvoice generateInvoice(TenantId tenantId, UUID clientId, LocalDate periodEnd, UUID preparedBy, List<InvoiceVat.Lower> lowerVat) {
        if (invoiceRepository.countAwaitingApproval(tenantId.getValue(), clientId) > 0) {
            throw new IllegalStateException("An invoice for this client is already waiting for approval. Approve or reject it first.");
        }
        WhseClient client = clientService.findActive(tenantId, clientId);
        WhseProfile profile = profileService.get(tenantId);

        LocalDate periodStart = invoiceRepository.findMostRecentForClient(tenantId.getValue(), clientId)
                .map(WhseBillingInvoice::getPeriodEnd)
                .orElseGet(() -> client.getOnboardedAt() != null ? client.getOnboardedAt() : periodEnd.minusMonths(1));
        if (!periodEnd.isAfter(periodStart)) {
            throw new IllegalArgumentException("periodEnd (" + periodEnd
                    + ") must be after the last billed period end (" + periodStart + ")");
        }
        long daysInPeriod = ChronoUnit.DAYS.between(periodStart, periodEnd);

        // Daily accruals are the source of truth. Only a period with no accruals at all (before the daily job
        // started) falls back to the old point-in-time snapshot, and says so in the log.
        List<WhseStorageAccrual> accruals = accrualRepository.findUnbilled(tenantId.getValue(), clientId, periodStart, periodEnd);
        List<za.co.handyflow.platform.warehousing.domain.model.WhseLocationAccrual> locationAccruals =
                locationAccrualRepository.findUnbilled(tenantId.getValue(), clientId, periodStart, periodEnd);
        BigDecimal locationFees = locationAccruals.stream()
                .map(za.co.handyflow.platform.warehousing.domain.model.WhseLocationAccrual::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2, RoundingMode.HALF_UP);
        BigDecimal storageFee;
        if (accruals.isEmpty() && locationAccruals.isEmpty()) {
            log.warn("[Warehousing] No daily storage accruals for client={} {}..{}; using the legacy point-in-time snapshot",
                    clientId, periodStart, periodEnd);
            storageFee = computeStorageFee(tenantId, clientId, client, profile, daysInPeriod);
        } else {
            // Per-unit storage plus the fixed pallet/bin fees; the latter are shown as their own line on the invoice.
            storageFee = accruals.stream().map(WhseStorageAccrual::getAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2, RoundingMode.HALF_UP).add(locationFees);
        }
        // Minimum storage charge (per 30 days, pro-rated to this period). The top-up is recorded on the invoice.
        BigDecimal minimumTopUp = BigDecimal.ZERO;
        // A contract's billable-day rule may pro-rate the minimum by the days it bills instead of every calendar day.
        long minimumDays = billingDays == null ? daysInPeriod : billingDays.book(tenantId).minimumDays(clientId, periodStart, periodEnd);
        BigDecimal floor = WhseTariffBook.proratedMinimum(
                tariffService.minimumStorageCharge(tenantId, clientId, periodEnd), minimumDays);
        if (storageFee.compareTo(floor) < 0) {
            minimumTopUp = floor.subtract(storageFee);
            storageFee = floor;
        }
        // A client with activity billing switched on is charged for the work done (its own price list); every other client keeps the estimate.
        BigDecimal handlingFee;
        List<java.util.UUID> activityChargeIds = List.of();
        if (activityInvoicing != null && activityInvoicing.enabled(tenantId, clientId)) {
            WhseActivityInvoiceService.Pick pick = activityInvoicing.pick(tenantId, clientId, periodEnd);
            handlingFee = pick.total();
            activityChargeIds = pick.ids();
        } else {
            handlingFee = computeHandlingFee(tenantId, clientId, client, profile, periodStart);
        }

        LocalDate invoiceDate = LocalDate.now();
        // Line 1 is storage, line 2 is handling.
        InvoiceVat.Result tax = vat.on(tenantId, invoiceDate, InvoiceVat.Before.none(), lowerVat, List.of(
                new InvoiceVat.Line(InvoiceVat.Supply.WAREHOUSE_STORAGE, storageFee), new InvoiceVat.Line(InvoiceVat.Supply.WAREHOUSE_HANDLING, handlingFee)));
        String invoiceNumber = numberGenerator.nextInvoiceNumber(tenantId);
        WhseBillingInvoice invoice = WhseBillingInvoice.create(tenantId.getValue(), clientId, invoiceNumber,
                periodStart, periodEnd, invoiceDate, invoiceDate.plusDays(30), storageFee, handlingFee, tax.vat());
        invoice.recordVat(tax);
        invoice.preparedBy(preparedBy);
        invoice.recordMinimumTopUp(minimumTopUp);
        invoice.recordLocationFees(locationFees);
        invoice = invoiceRepository.save(invoice);
        for (WhseStorageAccrual accrual : accruals) {
            accrual.markBilled(invoice.getId());
        }
        accrualRepository.saveAll(accruals);
        for (za.co.handyflow.platform.warehousing.domain.model.WhseLocationAccrual accrual : locationAccruals) {
            accrual.markBilled(invoice.getId());
        }
        locationAccrualRepository.saveAll(locationAccruals);
        if (!activityChargeIds.isEmpty()) {
            invoiceRepository.flush(); // the invoice row must exist before the charges point at it
            activityInvoicing.attach(tenantId, activityChargeIds, invoice.getId());
        }

        log.info("[Warehousing] Billing invoice prepared (awaiting approval) tenant={} client={} invoice={} storageFee={} handlingFee={} period={}..{}",
                tenantId.getValue(), clientId, invoiceNumber, storageFee, handlingFee, periodStart, periodEnd);
        return invoice;
    }

    @Transactional
    public WhseBillingInvoice approveInvoice(TenantId tenantId, UUID id, String note, UUID actor) {
        if (actor == null) throw new org.springframework.security.access.AccessDeniedException("Your user could not be identified, so this step cannot be recorded.");
        WhseBillingInvoice invoice = findActive(tenantId, id);
        if (!"DRAFT".equals(invoice.getStatus())) {
            throw new za.co.handyflow.platform.shared.HandyFlowException("This invoice has already been decided.",
                    org.springframework.http.HttpStatus.CONFLICT, "INVOICE_DECIDED");
        }
        boolean sole = actor.equals(invoice.getPreparedBy()) && duties.otherHolders(tenantId, APPROVE_PERMISSION, actor) == 0;
        duties.require(tenantId, APPROVE_PERMISSION, invoice.getPreparedBy(), actor,
                "The person who prepared this invoice cannot approve it. Ask another warehouse administrator.",
                "WHSE_BILLING_INVOICE", invoice.getId(), "approved their own client invoice " + invoice.getInvoiceNumber());
        invoice.approve(actor, blank(note), sole);
        invoice = invoiceRepository.save(invoice);
        postBillingRevenueJournal(tenantId, invoice);
        log.info("[Warehousing] Billing invoice approved tenant={} invoice={} by={} sole={}", tenantId.getValue(), invoice.getInvoiceNumber(), actor, sole);
        return invoice;
    }

    @Transactional
    public WhseBillingInvoice rejectInvoice(TenantId tenantId, UUID id, String note, UUID actor) {
        if (actor == null) throw new org.springframework.security.access.AccessDeniedException("Your user could not be identified, so this step cannot be recorded.");
        if (note == null || note.trim().length() < 5) throw new IllegalArgumentException("Give a reason for rejecting the invoice (at least 5 characters).");
        WhseBillingInvoice invoice = findActive(tenantId, id);
        if (!"DRAFT".equals(invoice.getStatus())) {
            throw new za.co.handyflow.platform.shared.HandyFlowException("This invoice has already been decided.",
                    org.springframework.http.HttpStatus.CONFLICT, "INVOICE_DECIDED");
        }
        invoice.reject(actor, note.trim());
        invoice = invoiceRepository.saveAndFlush(invoice);
        int released = accrualRepository.release(invoice.getId()) + locationAccrualRepository.release(invoice.getId())
                + (activityInvoicing == null ? 0 : activityInvoicing.release(tenantId, invoice.getId()));
        log.info("[Warehousing] Billing invoice rejected tenant={} invoice={} by={} accrualDaysReleased={}", tenantId.getValue(), invoice.getInvoiceNumber(), actor, released);
        return invoice;
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    @Transactional(readOnly = true)
    public Page<WhseBillingInvoice> listForClient(TenantId tenantId, UUID clientId, Pageable pageable) {
        return invoiceRepository.findByClient(tenantId.getValue(), clientId, pageable);
    }

    @Transactional(readOnly = true)
    public WhseBillingInvoice get(TenantId tenantId, UUID id) {
        return findActive(tenantId, id);
    }

    // ── Payments ─────────────────────────────────────────────────────────────────

    private static final InvoicePayments.Biller PAYMENTS = new InvoicePayments.Biller("warehousing", "Warehousing invoice", "whse_billing_invoices", "whse_invoice_payments",
            List.of(APPROVE_PERMISSION));

    /** Money received from the client. A row of its own in {@link InvoicePayments}, which also posts it. */
    @Transactional
    public WhseBillingInvoice recordPayment(TenantId tenantId, UUID invoiceId, InvoicePayments.Received received, UUID by, String byName) {
        payments.lock(tenantId, PAYMENTS, invoiceId);
        WhseBillingInvoice invoice = findActive(tenantId, invoiceId);
        if (payments.repeated(tenantId, PAYMENTS, invoiceId, received)) return invoice;
        if ("DRAFT".equals(invoice.getStatus()) || "REJECTED".equals(invoice.getStatus())) {
            throw new HandyFlowException("Only an approved invoice can be paid.", HttpStatus.CONFLICT, "INVOICE_NOT_PAYABLE");
        }
        payments.record(tenantId, PAYMENTS, invoiceId, invoice.getInvoiceNumber(), invoice.balance(), received, accountingOn(tenantId), by, byName);
        invoice.recordPayment(received.amount());
        return invoiceRepository.save(invoice);
    }

    @Transactional(readOnly = true)
    public InvoicePayments.Overview payments(TenantId tenantId, UUID invoiceId) {
        findActive(tenantId, invoiceId);
        return payments.overview(tenantId, PAYMENTS, invoiceId, accountingOn(tenantId));
    }

    /** Takes a payment back. Above the limit it waits for a second person, and the invoice stays as it is until then. */
    @Transactional
    public WhseBillingInvoice reversePayment(TenantId tenantId, UUID invoiceId, UUID paymentId, String reason, UUID by, String byName) {
        payments.lock(tenantId, PAYMENTS, invoiceId);
        WhseBillingInvoice invoice = findActive(tenantId, invoiceId);
        payments.reverse(tenantId, PAYMENTS, invoiceId, invoice.getInvoiceNumber(), paymentId, reason, by, byName).ifPresent(invoice::reversePayment);
        return invoiceRepository.save(invoice);
    }

    @Transactional
    public WhseBillingInvoice approveReversal(TenantId tenantId, UUID invoiceId, UUID paymentId, UUID by, String byName) {
        payments.lock(tenantId, PAYMENTS, invoiceId);
        WhseBillingInvoice invoice = findActive(tenantId, invoiceId);
        invoice.reversePayment(payments.approveReversal(tenantId, PAYMENTS, invoiceId, invoice.getInvoiceNumber(), paymentId, by, byName));
        return invoiceRepository.save(invoice);
    }

    @Transactional
    public void declineReversal(TenantId tenantId, UUID invoiceId, UUID paymentId) {
        payments.lock(tenantId, PAYMENTS, invoiceId);
        payments.declineReversal(tenantId, PAYMENTS, invoiceId, findActive(tenantId, invoiceId).getInvoiceNumber(), paymentId);
    }

    @Transactional
    public void postPaymentAgain(TenantId tenantId, UUID invoiceId, UUID paymentId, UUID bankAccountId) {
        payments.lock(tenantId, PAYMENTS, invoiceId);
        payments.postAgain(tenantId, PAYMENTS, invoiceId, findActive(tenantId, invoiceId).getInvoiceNumber(), paymentId, bankAccountId);
    }

    private boolean accountingOn(TenantId tenantId) { return seams == null || !seams.skip(tenantId, "accounting", "warehousing:payment"); }

    private BigDecimal computeStorageFee(TenantId tenantId, UUID clientId, WhseClient client, WhseProfile profile,
                                          long daysInPeriod) {
        BigDecimal storageFee = BigDecimal.ZERO;
        List<WhseInventory> positions = inventoryRepository.findAllForClient(tenantId.getValue(), clientId);
        Map<UUID, WhseItem> itemsById = itemRepository.findAllActiveForClient(tenantId.getValue(), clientId).stream()
                .collect(Collectors.toMap(WhseItem::getId, i -> i));

        for (WhseInventory position : positions) {
            if (position.getQtyOnHand().signum() <= 0) {
                continue;
            }
            WhseItem item = itemsById.get(position.getItemId());
            BigDecimal rate = resolveStorageRate(item, client, profile);
            if (rate == null) {
                log.warn("[Warehousing] No storage rate resolvable (item/client/profile default all unset) for item={} client={} tenant={} — this position contributes R0 to storage fee, not guessed",
                        position.getItemId(), clientId, tenantId.getValue());
                continue;
            }
            BigDecimal monthlyFee = position.getQtyOnHand().multiply(rate);
            BigDecimal prorated = monthlyFee.multiply(BigDecimal.valueOf(daysInPeriod))
                    .divide(DAYS_PER_MONTH, 2, RoundingMode.HALF_UP);
            storageFee = storageFee.add(prorated);
        }
        return storageFee;
    }

    private BigDecimal computeHandlingFee(TenantId tenantId, UUID clientId, WhseClient client, WhseProfile profile,
                                           LocalDate periodStart) {
        BigDecimal handlingFee = BigDecimal.ZERO;
        Instant since = periodStart.atStartOfDay(ZoneOffset.UTC).toInstant();

        BigDecimal receivingFeePerUnit = resolveReceivingFeePerUnit(client, profile);
        if (receivingFeePerUnit != null) {
            List<WhseInboundShipmentLine> receivedLines =
                    shipmentLineRepository.findReceivedForClientSince(tenantId.getValue(), clientId, since);
            BigDecimal totalReceived = receivedLines.stream()
                    .map(WhseInboundShipmentLine::getReceivedQty)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            handlingFee = handlingFee.add(totalReceived.multiply(receivingFeePerUnit));
        } else {
            log.warn("[Warehousing] No receiving fee rate resolvable for client={} tenant={} — receiving handling fee not billed this period",
                    clientId, tenantId.getValue());
        }

        List<WhseOutboundOrder> shippedOrders =
                outboundOrderRepository.findShippedForClientSince(tenantId.getValue(), clientId, periodStart);
        BigDecimal pickFeePerUnit = resolvePickFeePerUnit(client, profile);
        if (pickFeePerUnit != null) {
            for (WhseOutboundOrder order : shippedOrders) {
                List<WhseOutboundOrderLine> lines = outboundOrderLineRepository.findByOrder(tenantId.getValue(), order.getId());
                BigDecimal orderQty = lines.stream().map(WhseOutboundOrderLine::getQtyOrdered)
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
                handlingFee = handlingFee.add(orderQty.multiply(pickFeePerUnit));
            }
        } else if (!shippedOrders.isEmpty()) {
            log.warn("[Warehousing] No pick fee rate resolvable for client={} tenant={} — pick handling fee not billed for {} shipped order(s) this period",
                    clientId, tenantId.getValue(), shippedOrders.size());
        }

        BigDecimal packFeePerOrder = resolvePackFeePerOrder(client, profile);
        if (packFeePerOrder != null) {
            handlingFee = handlingFee.add(packFeePerOrder.multiply(BigDecimal.valueOf(shippedOrders.size())));
        } else if (!shippedOrders.isEmpty()) {
            log.warn("[Warehousing] No pack fee rate resolvable for client={} tenant={} — pack handling fee not billed for {} shipped order(s) this period",
                    clientId, tenantId.getValue(), shippedOrders.size());
        }
        return handlingFee;
    }

    /** Resolution order: item override -&gt; client override -&gt; profile default. Returns null if none is set anywhere. */
    private BigDecimal resolveStorageRate(WhseItem item, WhseClient client, WhseProfile profile) {
        if (item != null && item.getStorageRatePerUnitPerMonth() != null) return item.getStorageRatePerUnitPerMonth();
        if (client.getStorageRatePerUnitPerMonth() != null) return client.getStorageRatePerUnitPerMonth();
        return profile != null ? profile.getDefaultStorageRatePerUnitPerMonth() : null;
    }

    private BigDecimal resolveReceivingFeePerUnit(WhseClient client, WhseProfile profile) {
        if (client.getReceivingFeePerUnit() != null) return client.getReceivingFeePerUnit();
        return profile != null ? profile.getDefaultReceivingFeePerUnit() : null;
    }

    private BigDecimal resolvePickFeePerUnit(WhseClient client, WhseProfile profile) {
        if (client.getPickFeePerUnit() != null) return client.getPickFeePerUnit();
        return profile != null ? profile.getDefaultPickFeePerUnit() : null;
    }

    private BigDecimal resolvePackFeePerOrder(WhseClient client, WhseProfile profile) {
        if (client.getPackFeePerOrder() != null) return client.getPackFeePerOrder();
        return profile != null ? profile.getDefaultPackFeePerOrder() : null;
    }

    private void postBillingRevenueJournal(TenantId tenantId, WhseBillingInvoice invoice) {
        if (seams != null && seams.skip(tenantId, "accounting", "warehousing:invoice")) return;
        try {
            UUID arAccountId = findAccountByCode(tenantId, AR_ACCOUNT_CODE);
            UUID revenueAccountId = findAccountByCode(tenantId, REVENUE_ACCOUNT_CODE);
            if (arAccountId == null || revenueAccountId == null) {
                accountingFacade.recordPostingFailure(tenantId, PostingKeys.of("warehousing", "invoice-issued", invoice.getId()),
                        "Warehousing billing: " + invoice.getInvoiceNumber(), "Chart of Accounts is missing account " + (arAccountId == null ? AR_ACCOUNT_CODE : REVENUE_ACCOUNT_CODE));
                return;
            }
            boolean hasVat = invoice.getVatAmount() != null && invoice.getVatAmount().compareTo(BigDecimal.ZERO) > 0;
            UUID vatAccountId = null;
            if (hasVat) {
                vatAccountId = findAccountByCode(tenantId, VAT_ACCOUNT_CODE);
                if (vatAccountId == null) {
                    accountingFacade.recordPostingFailure(tenantId, PostingKeys.of("warehousing", "invoice-issued", invoice.getId()),
                        "Warehousing billing: " + invoice.getInvoiceNumber(), "Chart of Accounts is missing account " + VAT_ACCOUNT_CODE);
                    return;
                }
            }

            List<CreateJournalEntryRequest.JournalLineRequest> lines = new java.util.ArrayList<>();
            lines.add(new CreateJournalEntryRequest.JournalLineRequest(
                    arAccountId, "Warehousing — " + invoice.getInvoiceNumber(), invoice.getTotal(), null));
            lines.add(new CreateJournalEntryRequest.JournalLineRequest(
                    revenueAccountId, "Storage + handling revenue — " + invoice.getInvoiceNumber(), null,
                    invoice.getSubtotal()));
            if (hasVat) {
                lines.add(new CreateJournalEntryRequest.JournalLineRequest(
                        vatAccountId, "VAT output — " + invoice.getInvoiceNumber(), null, invoice.getVatAmount()));
            }

            CreateJournalEntryRequest req = new CreateJournalEntryRequest(
                    LocalDate.now(), "Warehousing billing: " + invoice.getInvoiceNumber(),
                    invoice.getInvoiceNumber(), "MANUAL", lines);

            // Finance patch F3/F4: posted once per business event, in its own transaction; a failure is queued in Accounting.
            JournalEntryResponse created = accountingFacade.postOnceOrRecord(tenantId, PostingKeys.of("warehousing", "invoice-issued", invoice.getId()), req);
            log.info("[Warehousing] Posted billing revenue journal for invoice={} tenant={}",
                    invoice.getInvoiceNumber(), tenantId.getValue());
        } catch (Exception e) {
            log.error("[Warehousing] Failed to post billing revenue journal for invoice={} tenant={}: {}",
                    invoice.getId(), tenantId.getValue(), e.getMessage(), e);
        }
    }

    private UUID findAccountByCode(TenantId tenantId, String code) {
        List<AccountResponse> accounts = accountingFacade.getAccounts(tenantId);
        return accounts.stream()
                .filter(a -> code.equals(a.accountCode()))
                .map(AccountResponse::id)
                .findFirst()
                .orElse(null);
    }

    private WhseBillingInvoice findActive(TenantId tenantId, UUID id) {
        return invoiceRepository.findByTenantAndId(tenantId.getValue(), id)
                .orElseThrow(() -> new ResourceNotFoundException("WhseBillingInvoice", id.toString()));
    }
}
