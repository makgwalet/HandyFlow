// fuel/application/internal/FuelService.java

package za.co.handyflow.platform.fuel.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.approvals.application.ApprovalFacade;
import za.co.handyflow.platform.approvals.dto.ApprovalRequestResponse;
import za.co.handyflow.platform.fuel.FuelDispatchedToVehicleEvent;
import za.co.handyflow.platform.fuel.domain.model.*;
import za.co.handyflow.platform.fuel.domain.repository.*;
import za.co.handyflow.platform.fuel.dto.*;
import za.co.handyflow.platform.notifications.application.NotificationRequest;
import za.co.handyflow.platform.notifications.application.Recipient;
import za.co.handyflow.platform.notifications.application.TenantAdminRecipients;
import za.co.handyflow.platform.notifications.application.internal.NotificationService;
import za.co.handyflow.platform.notifications.domain.model.NotificationType;
import za.co.handyflow.platform.shared.SettingOverrides;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * FIX: backlog 5.3 — dispatchFuel()'s body had been corrupted in an
 * earlier pass (the patch instructions' own explanatory prose had
 * ended up pasted into the method body instead of the actual code) —
 * the tank lookup, stock removal, dispatch creation, and the 5.1
 * event-publish were all missing entirely. Reconstructed completely
 * from confirmed prior content; the fuel would never have actually
 * been dispensed with the broken version, regardless of whether it
 * even compiled.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FuelService {

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private FuelScopeService scope;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.fuel.domain.repository.FuelSupplierInvoiceReceiptRepository supplierInvoiceLinks;

    /** Audit E2: the company's dip tolerance and SMS limit. Optional so unit tests can build the service without it (then every shortfall alerts, as before). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.fuel.domain.repository.FuelSettingsRepository dipSettings;

    /** What a depot has set for itself. Optional for the same reason. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private SettingOverrides settingOverrides;

    /** Audit E1: runs the approval submit after the dispatch commits. Optional so unit tests can build the service without it. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private FuelAfterCommit afterCommit;

    /** Audit P0-1: where the receiver's signature image is kept. */
    private final FuelSignatureStore signatureStore;

    private static java.util.UUID currentUserOrNull() {
        try { return za.co.handyflow.platform.shared.TenantContext.getCurrentUserId(); }
        catch (RuntimeException ex) { return null; }
    }

    private final FuelTankRepository     tankRepository;
    private final FuelSupplierRepository supplierRepository;
    private final FuelPurchasingService purchasing;
    private final FuelReceiptRepository  receiptRepository;
    private final FuelDispatchRepository dispatchRepository;
    private final za.co.handyflow.platform.fuel.domain.repository.FuelDepotRepository depotRepository;
    private final DipReadingRepository   dipRepository;
    private final FuelDeliveryRepository deliveryRepository;
    private final ReceiptNumberGenerator receiptNumberGenerator;
    private final NotificationService    notificationService;
    private final TenantAdminRecipients  tenantAdminRecipients;
    private final FuelReconciliationPdfGenerator reconciliationPdfGenerator;
    private final FuelUsageReportPdfGenerator usageReportPdfGenerator;
    private final FuelSupplierStatementPdfGenerator supplierStatementPdfGenerator;
    // FIX: backlog 5.1 — publishes FuelDispatchedToVehicleEvent so
    // fleet's own listener can reconcile this into cost-per-km. See
    // that event's own Javadoc for the full rationale.
    private final ApplicationEventPublisher eventPublisher;
    // FIX: backlog 5.3 — submits dispatches for post-hoc review.
    private final ApprovalFacade approvalFacade;
    private final za.co.handyflow.platform.crm.CrmFacade crmFacade;
    private final FuelStockLedger ledger;
    private final FuelCustomerAccountRepository accountRepository;
    private final FuelCustomerSiteRepository siteRepository;
    private final FuelOrderFulfilment orderFulfilment;
    private final FuelStockService stockService;
    private final FuelPushEventService pushEvents;
    private final FuelAlertRecipientService alertRecipients;

    @Value("${fuel.forecast.lookback-days:30}")
    private int forecastLookbackDays = 30;

    // ── Tanks ─────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<TankResponse> getTanks(TenantId tenantId) {
        return tankRepository.findAllActive(tenantId).stream()
                .map(this::toTankResponse).toList();
    }

    @Transactional(readOnly = true)
    public TankResponse getTank(TenantId tenantId, UUID id) {
        return tankRepository.findActiveById(tenantId, id)
                .map(this::toTankResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Tank", id.toString()));
    }

    @Transactional
    public TankResponse createTank(TenantId tenantId, CreateTankRequest req) {
        FuelTank tank = FuelTank.create(tenantId, req.name(), req.fuelType(),
                req.capacityLitres(), req.location(), req.lowThresholdPct());
        tankRepository.save(tank);
        log.info("Created fuel tank={} tenant={}", tank.getName(), tenantId);
        return toTankResponse(tank);
    }

    @Transactional
    public TankResponse updateTank(TenantId tenantId, UUID id, UpdateTankRequest req) {
        // Locked, so an edit cannot race a receipt or dispatch and slip a capacity or type change past the stock check.
        FuelTank tank = findActiveTankForUpdate(tenantId, id);
        String typeBefore = tank.getFuelType();
        java.math.BigDecimal capacityBefore = tank.getCapacityLitres();
        tank.update(req.name(), req.fuelType(), req.capacityLitres(), req.location(), req.lowThresholdPct());
        tankRepository.save(tank);
        log.info("Updated fuel tank={} tenant={} type {}->{} capacity {}->{}", id, tenantId, typeBefore, tank.getFuelType(), capacityBefore, tank.getCapacityLitres());
        return toTankResponse(tank);
    }

    @Transactional
    public void deactivateTank(TenantId tenantId, UUID id, UUID deactivatedBy) {
        FuelTank tank = findActiveTank(tenantId, id);
        tank.softDelete(deactivatedBy);
        tankRepository.save(tank);
        log.info("Deactivated fuel tank={} tenant={}", id, tenantId);
    }

    /**
     * FIX: "no tank capacity/utilization forecasting" gap — the audit's own
     * framing: "given consumption rate (dispatches) and current level are
     * both tracked, a simple 'days until empty at current usage' projection
     * would be a natural, low-effort addition directly useful for reorder
     * timing." Batched across every active tank in one query rather than
     * one call per tank (see FuelStockLedger.outflowByTank).
     * <p>
     * Deliberately a simple trailing-average model — total litres dispensed
     * over the lookback window divided by the window length — not a
     * weighted or seasonally-adjusted forecast. A tank with no dispatch
     * activity in the window reports hasSufficientData=false rather than an
     * infinite or zero days-until-empty, since neither of those would be a
     * meaningful answer to "when will this run out." Also false until the tank
     * has a week of history since its first outflow.
     */
    @Transactional(readOnly = true)
    public List<TankUtilizationForecastResponse> getUtilizationForecasts(TenantId tenantId) { return getUtilizationForecasts(tenantId, null); }

    /** Fewer days than this since the first outflow is too little to say how fast a tank is emptying. */
    static final long MIN_FORECAST_HISTORY_DAYS = 7;

    /**
     * Days to average usage over: the lookback, but not more than the time since the tank first had fuel leave it, and at least one day.
     * A tank that started selling 5 days ago and used 500 L is using 100 L a day, not 17.
     */
    static long forecastWindowDays(Instant firstOutflowAt, Instant now, long lookbackDays) {
        if (firstOutflowAt == null) return Math.max(1, lookbackDays);
        long since = ChronoUnit.DAYS.between(firstOutflowAt, now);
        return Math.max(1, Math.min(lookbackDays, since));
    }

    /** True once the tank has at least a week of history since its first outflow. */
    static boolean enoughForecastHistory(Instant firstOutflowAt, Instant now) {
        return firstOutflowAt != null && ChronoUnit.DAYS.between(firstOutflowAt, now) >= MIN_FORECAST_HISTORY_DAYS;
    }

    /** {@code allowedTankIds} null means no depot limit. */
    @Transactional(readOnly = true)
    public List<TankUtilizationForecastResponse> getUtilizationForecasts(TenantId tenantId, Set<UUID> allowedTankIds) {
        List<FuelTank> tanks = tankRepository.findAllActive(tenantId).stream().filter(t -> allowedTankIds == null || allowedTankIds.contains(t.getId())).toList();
        Instant to = Instant.now();
        Instant from = to.minus(forecastLookbackDays, ChronoUnit.DAYS);

        // Usage comes from the stock ledger, not just dispatches: forecourt tanks (shift sales) and depot tanks (deliveries, transfers) have outflows too.
        List<UUID> tankIds = tanks.stream().map(FuelTank::getId).toList();
        var usageByTank = ledger.outflowByTank(tenantId, tankIds, from, to);
        var firstOutflow = ledger.firstOutflowByTank(tenantId, tankIds);

        return tanks.stream().map(tank -> {
            BigDecimal totalUsed = usageByTank.getOrDefault(tank.getId(), BigDecimal.ZERO);
            boolean sufficient = totalUsed.compareTo(BigDecimal.ZERO) > 0 && enoughForecastHistory(firstOutflow.get(tank.getId()), to);

            BigDecimal avgDaily = BigDecimal.ZERO;
            Integer daysUntilEmpty = null;
            LocalDate projectedEmptyDate = null;

            if (sufficient) {
                avgDaily = totalUsed.divide(BigDecimal.valueOf(forecastWindowDays(firstOutflow.get(tank.getId()), to, forecastLookbackDays)), 2, RoundingMode.HALF_UP);
                if (avgDaily.compareTo(BigDecimal.ZERO) > 0) {
                    daysUntilEmpty = tank.getCurrentLitres()
                            .divide(avgDaily, 0, RoundingMode.FLOOR).intValue();
                    projectedEmptyDate = LocalDate.now(ZoneId.of("Africa/Johannesburg")).plusDays(daysUntilEmpty);
                }
            }

            return new TankUtilizationForecastResponse(tank.getId(), tank.getName(), avgDaily,
                    daysUntilEmpty, projectedEmptyDate, forecastLookbackDays, sufficient);
        }).toList();
    }

    /**
     * FIX: "no reorder-point automation" gap — the low-stock banner's
     * "Receive stock" button just navigated to a blank manual form. This
     * backs a pre-filled version: suggested quantity tops the tank back up
     * to capacity, and the last receipt on this tank (if any) suggests
     * carrying forward the same supplier and price — a starting point the
     * person filling the form can always override, not a binding choice.
     */
    @Transactional(readOnly = true)
    public ReorderSuggestionResponse getReorderSuggestion(TenantId tenantId, UUID tankId) {
        FuelTank tank = findActiveTank(tenantId, tankId);
        BigDecimal suggestedLitres = tank.getCapacityLitres().subtract(tank.getCurrentLitres());
        if (suggestedLitres.compareTo(BigDecimal.ZERO) < 0) suggestedLitres = BigDecimal.ZERO;

        UUID lastSupplierId = null;
        String lastSupplierName = null;
        BigDecimal lastPricePerLitre = null;

        var lastReceipt = receiptRepository.findMostRecentForTank(tenantId, tankId);
        if (lastReceipt.isPresent()) {
            FuelReceipt receipt = lastReceipt.get();
            lastPricePerLitre = receipt.getPricePerLitre();
            if (receipt.getSupplierId() != null) {
                lastSupplierId = receipt.getSupplierId();
                // Supplier may have since been deleted — name is best-effort, id is still passed through.
                lastSupplierName = supplierRepository.findActiveById(tenantId, receipt.getSupplierId())
                        .map(FuelSupplier::getName)
                        .orElse(null);
            }
        }

        return new ReorderSuggestionResponse(tank.getId(), tank.getName(),
                tank.getCapacityLitres(), tank.getCurrentLitres(), suggestedLitres,
                lastSupplierId, lastSupplierName, lastPricePerLitre);
    }

    /**
     * FIX: "no stock reconciliation / dip-variance report PDF" gap — the
     * audit's own framing: "given how central the variance-detection
     * feature is, there's no exportable document a depot manager could
     * hand to ops/security when investigating a suspected theft, only the
     * in-app dip history list." from/to default to the last 90 days when
     * not supplied — long enough to show a pattern, short enough to stay a
     * reasonable page count.
     */
    @Transactional(readOnly = true)
    public byte[] generateReconciliationReport(TenantId tenantId, UUID tankId, Instant from, Instant to) {
        FuelTank tank = findActiveTank(tenantId, tankId);
        Instant rangeTo   = to != null ? to : Instant.now();
        Instant rangeFrom = from != null ? from : rangeTo.minus(90, java.time.temporal.ChronoUnit.DAYS);

        List<DipReading> readings = dipRepository.findByTankAndReadAtBetween(tenantId, tankId, rangeFrom, rangeTo);
        DipLimits limits = dipLimits(tenantId, tank);
        // A shortage is marked only beyond the dip tolerance, the same rule the live alert uses; with none set, every shortfall is marked as before.
        return reconciliationPdfGenerator.generate(tenantId, tank, readings, rangeFrom, rangeTo,
                d -> dipAction(limits, d) != FuelDipVariancePolicy.Action.WITHIN_TOLERANCE);
    }

    /**
     * FIX: "no monthly fuel-usage report PDF" gap — dispatch data (litres out,
     * by recipient/vehicle) was dashboard/rollup-only, with no exportable
     * report for cost allocation across vehicles/cost-centers. Defaults to
     * the current calendar month when no range is given, since "monthly" is
     * the framing the audit itself used, but accepts any from/to for a
     * custom period.
     */
    @Transactional(readOnly = true)
    public byte[] generateUsageReport(TenantId tenantId, Instant from, Instant to) { return generateUsageReport(tenantId, from, to, null); }

    /** {@code allowedTankIds} null means no depot limit; otherwise only dispatches from those tanks are in the report. */
    @Transactional(readOnly = true)
    public byte[] generateUsageReport(TenantId tenantId, Instant from, Instant to, Set<UUID> allowedTankIds) {
        Instant rangeTo   = to != null ? to : Instant.now();
        Instant rangeFrom = from != null ? from : rangeTo.atZone(java.time.ZoneId.of("Africa/Johannesburg"))
                .toLocalDate().withDayOfMonth(1).atStartOfDay(java.time.ZoneId.of("Africa/Johannesburg")).toInstant();

        List<FuelDispatch> dispatches = dispatchRepository.findByTenantAndDispatchedAtBetween(tenantId, rangeFrom, rangeTo).stream()
                .filter(d -> allowedTankIds == null || allowedTankIds.contains(d.getTankId())).toList();
        return usageReportPdfGenerator.generate(tenantId, dispatches, rangeFrom, rangeTo);
    }

    // FIX (fuel cost/margin engine, agreed design): the margin report
    // itself. Combines deliveries (always customer-billed) and
    // dispatches (customer-billed OR internal — both included, per the
    // agreed design that internal fuel cost should be visible too, just
    // without a margin figure). Reuses the same default-to-current-month
    // convention as generateUsageReport() above for consistency. Labels
    // use receiverName/recipientName directly off each entity rather
    // than resolving customer/vehicle/asset names via extra queries —
    // keeps this report self-contained and avoids N+1 lookups across
    // three different entity types for what's fundamentally a financial
    // summary, not a detail view.
    @Transactional(readOnly = true)
    public FuelMarginReportResponse generateMarginReport(TenantId tenantId, Instant from, Instant to) { return generateMarginReport(tenantId, from, to, null); }

    /** {@code allowedTankIds} null means no depot limit; otherwise only deliveries and dispatches from those tanks, and totals for those. */
    @Transactional(readOnly = true)
    public FuelMarginReportResponse generateMarginReport(TenantId tenantId, Instant from, Instant to, Set<UUID> allowedTankIds) {
        Instant rangeTo   = to != null ? to : Instant.now();
        Instant rangeFrom = from != null ? from : rangeTo.atZone(java.time.ZoneId.of("Africa/Johannesburg"))
                .toLocalDate().withDayOfMonth(1).atStartOfDay(java.time.ZoneId.of("Africa/Johannesburg")).toInstant();

        List<FuelDelivery> deliveries = deliveryRepository.findDeliveredBetween(tenantId, rangeFrom, rangeTo).stream()
                .filter(d -> allowedTankIds == null || allowedTankIds.contains(d.getTankId())).toList();
        List<FuelDispatch> dispatches = dispatchRepository.findByTenantAndDispatchedAtBetween(tenantId, rangeFrom, rangeTo).stream()
                .filter(d -> allowedTankIds == null || allowedTankIds.contains(d.getTankId())).toList();

        List<FuelMarginLineResponse> lines = new java.util.ArrayList<>();
        BigDecimal totalRevenue = BigDecimal.ZERO;
        BigDecimal totalCostOfRevenueGenerating = BigDecimal.ZERO;
        BigDecimal totalInternalLitres = BigDecimal.ZERO;
        BigDecimal totalInternalCost = BigDecimal.ZERO;
        int transactionsWithoutCostData = 0;

        for (FuelDelivery d : deliveries) {
            BigDecimal revenue = d.getTotalAmount();
            BigDecimal cost = d.getCostPerLitreAtSale() != null
                    ? d.getCostPerLitreAtSale().multiply(d.getLitresDelivered()) : null;
            BigDecimal margin = cost != null ? revenue.subtract(cost) : null;
            BigDecimal marginPct = (margin != null && revenue.compareTo(BigDecimal.ZERO) > 0)
                    ? margin.divide(revenue, 4, java.math.RoundingMode.HALF_UP).multiply(BigDecimal.valueOf(100)) : null;
            if (cost == null) transactionsWithoutCostData++;
            else { totalRevenue = totalRevenue.add(revenue); totalCostOfRevenueGenerating = totalCostOfRevenueGenerating.add(cost); }

            lines.add(new FuelMarginLineResponse("DELIVERY", d.getId(), d.getTankId(), d.getDeliveredAt(),
                    d.getLitresDelivered(), d.getPricePerLitre(), d.getCostPerLitreAtSale(),
                    revenue, cost, margin, marginPct, d.getReceiverName()));
        }

        for (FuelDispatch d : dispatches) {
            boolean billed = d.getPricePerLitre() != null;
            BigDecimal revenue = billed ? d.getPricePerLitre().multiply(d.getLitresDispensed()) : null;
            BigDecimal cost = d.getCostPerLitreAtSale() != null
                    ? d.getCostPerLitreAtSale().multiply(d.getLitresDispensed()) : null;
            BigDecimal margin = (billed && cost != null) ? revenue.subtract(cost) : null;
            BigDecimal marginPct = (margin != null && revenue.compareTo(BigDecimal.ZERO) > 0)
                    ? margin.divide(revenue, 4, java.math.RoundingMode.HALF_UP).multiply(BigDecimal.valueOf(100)) : null;

            if (cost == null) transactionsWithoutCostData++;
            else if (billed) { totalRevenue = totalRevenue.add(revenue); totalCostOfRevenueGenerating = totalCostOfRevenueGenerating.add(cost); }
            else { totalInternalLitres = totalInternalLitres.add(d.getLitresDispensed()); totalInternalCost = totalInternalCost.add(cost); }

            lines.add(new FuelMarginLineResponse("DISPATCH", d.getId(), d.getTankId(), d.getDispatchedAt(),
                    d.getLitresDispensed(), d.getPricePerLitre(), d.getCostPerLitreAtSale(),
                    revenue, cost, margin, marginPct, d.getRecipientName()));
        }

        BigDecimal totalMargin = totalRevenue.subtract(totalCostOfRevenueGenerating);
        BigDecimal marginPercent = totalRevenue.compareTo(BigDecimal.ZERO) > 0
                ? totalMargin.divide(totalRevenue, 4, java.math.RoundingMode.HALF_UP).multiply(BigDecimal.valueOf(100)) : null;

        return new FuelMarginReportResponse(
                rangeFrom.atZone(java.time.ZoneId.of("Africa/Johannesburg")).toLocalDate(),
                rangeTo.atZone(java.time.ZoneId.of("Africa/Johannesburg")).toLocalDate(),
                totalRevenue, totalCostOfRevenueGenerating, totalMargin, marginPercent,
                totalInternalLitres, totalInternalCost, transactionsWithoutCostData, lines);
    }

    /**
     * FIX: "no supplier statement/receiving report PDF" gap — receipts
     * already capture supplier, litres, and cost per delivery, but there
     * was no rolled-up "everything received from Supplier X this month"
     * document. Defaults to the current calendar month, same reasoning as
     * generateUsageReport(). Tank names are resolved in bulk here (not
     * inside the PDF generator) so the generator stays a pure rendering
     * layer with no repository dependencies of its own.
     */
    @Transactional(readOnly = true)
    public byte[] generateSupplierStatement(TenantId tenantId, UUID supplierId, Instant from, Instant to) {
        FuelSupplier supplier = supplierRepository.findActiveById(tenantId, supplierId)
                .orElseThrow(() -> new ResourceNotFoundException("Supplier", supplierId.toString()));

        Instant rangeTo   = to != null ? to : Instant.now();
        Instant rangeFrom = from != null ? from : rangeTo.atZone(java.time.ZoneId.of("Africa/Johannesburg"))
                .toLocalDate().withDayOfMonth(1).atStartOfDay(java.time.ZoneId.of("Africa/Johannesburg")).toInstant();

        List<FuelReceipt> receipts = receiptRepository.findBySupplierAndReceivedAtBetween(tenantId, supplierId, rangeFrom, rangeTo);
        // Deactivated tanks too: a receipt into a tank that has since been retired must still name it.
        Map<UUID, String> tankNames = tankRepository.findAllIncludingDeactivated(tenantId).stream()
                .collect(java.util.stream.Collectors.toMap(FuelTank::getId, FuelTank::getName, (a, b) -> a));

        return supplierStatementPdfGenerator.generate(tenantId, supplier, receipts, tankNames, rangeFrom, rangeTo);
    }

    // ── Suppliers ─────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<SupplierResponse> getSuppliers(TenantId tenantId) {
        return supplierRepository.findAllActive(tenantId).stream()
                .map(this::toSupplierResponse).toList();
    }

    @Transactional
    public SupplierResponse createSupplier(TenantId tenantId, CreateSupplierRequest req) {
        FuelSupplier supplier = FuelSupplier.create(tenantId, req.name(),
                req.contactName(), req.contactPhone(),
                req.contactEmail(), req.accountNumber());
        supplierRepository.save(supplier);
        return toSupplierResponse(supplier);
    }

    // ── Receipts (receiving stock) ────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Page<ReceiptResponse> getReceipts(TenantId tenantId, Pageable pageable) { return getReceipts(tenantId, null, pageable); }

    /** {@code allowedTankIds} null means no depot limit; otherwise only receipts into those tanks. */
    @Transactional(readOnly = true)
    public Page<ReceiptResponse> getReceipts(TenantId tenantId, Set<UUID> allowedTankIds, Pageable pageable) {
        if (allowedTankIds != null && allowedTankIds.isEmpty()) return Page.empty(pageable);
        return (allowedTankIds == null ? receiptRepository.findAllActive(tenantId, pageable) : receiptRepository.findActiveForTanks(tenantId, allowedTankIds, pageable))
                .map(this::toReceiptResponse);
    }

    /** One South African calendar month of receipts (newest first), so an older month is not cut off by the latest-N limit of the plain list. */
    @Transactional(readOnly = true)
    public Page<ReceiptResponse> getReceiptsInMonth(TenantId tenantId, Set<UUID> allowedTankIds, java.time.YearMonth month, Pageable pageable) {
        if (allowedTankIds != null && allowedTankIds.isEmpty()) return Page.empty(pageable);
        Instant[] r = FuelListSummaryService.monthRange(month);
        return (allowedTankIds == null ? receiptRepository.findActiveBetween(tenantId, r[0], r[1], pageable)
                : receiptRepository.findActiveForTanksBetween(tenantId, allowedTankIds, r[0], r[1], pageable))
                .map(this::toReceiptResponse);
    }

    @Transactional
    public ReceiptResponse receiveFuel(TenantId tenantId, UUID tankId,
                                       ReceiveFuelRequest req) {
        requireSupplier(tenantId, req.supplierId());
        FuelTank tank = findActiveTankForUpdate(tenantId, tankId); // the tank row lock also serialises two sends of the same request
        // A replay of a request the server already saved returns that receipt. Stock is never added twice.
        if (req.clientRequestId() != null) {
            var existing = receiptRepository.findByClientRequest(tenantId, tankId, req.clientRequestId());
            if (existing.isPresent()) {
                log.info("Receipt request {} for tank {} already saved; returning the first receipt", req.clientRequestId(), tankId);
                return toReceiptResponse(existing.get());
            }
        }
        if (req.purchaseOrderId() != null) {
            purchasing.checkReceivable(tenantId, req.purchaseOrderId(), req.supplierId(), tank.getFuelType(), req.litresReceived());
        }
        var levelBefore = tank.getCurrentLitres();

        // addStock validates capacity — throws if would overflow.
        // Now also recalculates the tank's weighted-average cost —
        // see FuelTank.addStock()'s own comment for the formula.
        // Phase 7b: the tank's cost is built from the supplier price plus any freight entered for this delivery.
        var levelAfter = tank.addStock(req.litresReceived(), FuelReceipt.landedPrice(req.pricePerLitre(), req.litresReceived(), req.freightAmount()));
        tankRepository.save(tank);

        FuelReceipt receipt = FuelReceipt.create(tenantId, tankId,
                req.supplierId(), req.litresReceived(), req.pricePerLitre(),
                req.receivedAt(), req.deliveryNote(), req.invoiceRef(),
                levelBefore, levelAfter);
        receipt.withClientRequestId(req.clientRequestId());
        receipt.assignPurchaseOrder(req.purchaseOrderId());
        receipt.recordFreight(req.freightAmount(), req.freightNote());
        receiptRepository.save(receipt);
        if (req.purchaseOrderId() != null) purchasing.resync(tenantId, req.purchaseOrderId());
        ledger.post(tank, FuelStockMovement.Type.RECEIPT, req.litresReceived(), "RECEIPT", receipt.getId(),
                req.deliveryNote() != null ? "Delivery note " + req.deliveryNote() : null);

        log.info("Fuel received tank={} litres={} supplier={}",
                tank.getName(), req.litresReceived(), req.supplierId());
        return toReceiptResponse(receipt);
    }

    // ── Dispatches (issuing fuel) ─────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Page<DispatchResponse> getDispatches(TenantId tenantId, Pageable pageable) { return getDispatches(tenantId, null, pageable); }

    @Transactional(readOnly = true)
    public Page<DispatchResponse> getDispatches(TenantId tenantId, Set<UUID> allowedTankIds, Pageable pageable) {
        if (allowedTankIds != null && allowedTankIds.isEmpty()) return Page.empty(pageable);
        return (allowedTankIds == null ? dispatchRepository.findAllActive(tenantId, pageable) : dispatchRepository.findActiveForTanks(tenantId, allowedTankIds, pageable))
                .map(this::toDispatchResponse);
    }

    /** One South African calendar month of dispatches (newest first), so an older month is not cut off by the latest-N limit of the plain list. */
    @Transactional(readOnly = true)
    public Page<DispatchResponse> getDispatchesInMonth(TenantId tenantId, Set<UUID> allowedTankIds, java.time.YearMonth month, Pageable pageable) {
        if (allowedTankIds != null && allowedTankIds.isEmpty()) return Page.empty(pageable);
        Instant[] r = FuelListSummaryService.monthRange(month);
        return (allowedTankIds == null ? dispatchRepository.findActiveBetween(tenantId, r[0], r[1], pageable)
                : dispatchRepository.findActiveForTanksBetween(tenantId, allowedTankIds, r[0], r[1], pageable))
                .map(this::toDispatchResponse);
    }

    // FIX (P1 backlog): submitDispatchForReview()'s own call-site comment
    // already pointed at exactly this — "See ApprovalRequestResponse
    // queryable via approvalFacade.getLatestRequestForEntity(...) for a
    // UI to show review status alongside the dispatch" — but nothing
    // ever exposed that facade call through an endpoint. Returns empty
    // for a dispatch that was auto-approved (no rule configured) or
    // predates this feature, matching getLatestRequestForEntity's own
    // Optional semantics — the controller maps that to a plain null.
    @Transactional(readOnly = true)
    public ApprovalRequestResponse getDispatchApprovalStatus(TenantId tenantId, UUID dispatchId) {
        return approvalFacade.getLatestRequestForEntity(tenantId, "fuel", "DISPATCH", dispatchId)
                .orElse(null);
    }

    /**
     * FIX: backlog 5.3 — reconstructed after this method's body was
     * found corrupted (patch-instruction prose had ended up pasted into
     * the body in place of real code). The physical dispensing logic
     * below — tank lookup, stock removal, dispatch record creation, the
     * 5.1 event-publish — is completely unchanged from before 5.3;
     * submitDispatchForReview() is the only new call, added at the end,
     * after everything physical has already happened.
     */
    @Transactional
    public DispatchResponse dispatchFuel(TenantId tenantId, UUID tankId,
                                         DispatchFuelRequest req, UUID actingUserId) {
        requireCustomer(tenantId, req.customerId());
        if ((req.projectId() == null) != (req.projectBudgetLineId() == null))
            throw new IllegalArgumentException("Choose both the project and its budget line, or neither.");
        if (req.projectId() != null && req.vehicleId() == null)
            throw new IllegalArgumentException("Fuel can be charged to a project only when it is issued to a vehicle.");
        if (req.destinationTankId() != null) return dispatchIntoForecourtTank(tenantId, tankId, req, actingUserId);
        FuelTank tank = findActiveTankForUpdate(tenantId, tankId);
        var levelBefore = tank.getCurrentLitres();
        boolean wasLow = tank.isLow();
        if (req.destinationDepotId() != null) {
            // A supply run to a forecourt: the destination must be an active depot of this company, and not the depot the fuel leaves.
            depotRepository.findActiveById(tenantId, req.destinationDepotId())
                    .orElseThrow(() -> new za.co.handyflow.platform.shared.ResourceNotFoundException("Depot", req.destinationDepotId().toString()));
            if (req.destinationDepotId().equals(tank.getDepotId())) throw new IllegalArgumentException("The destination is the depot the fuel leaves. Choose the forecourt it is delivered to.");
        }

        // Never silently take fuel reserved for someone else.
        ledger.requireUnreserved(tank, req.litresDispensed(), java.math.BigDecimal.ZERO);
        // removeStock validates sufficient fuel — throws if insufficient
        var levelAfter = tank.removeStock(req.litresDispensed());
        tankRepository.save(tank);

        FuelDispatch dispatch = FuelDispatch.create(tenantId, tankId,
                req.vehicleId(), req.assetId(), req.customerId(),
                req.recipientName(), req.litresDispensed(), req.pricePerLitre(),
                req.dispatchedAt(), req.odometerReading(), req.hoursReading(),
                req.authorisedBy(), req.notes(), levelBefore, levelAfter);
        // Fuel cost/margin engine — captured for every dispatch, not
        // just customer-billed ones, per the agreed design. See
        // FuelDispatch.recordCostSnapshot()'s own comment.
        dispatch.recordCostSnapshot(tank.getCostPerLitreWac());
        dispatch.setDestinationDepot(req.destinationDepotId());
        if (req.projectId() != null) dispatch.chargeToProject(req.projectId(), req.projectBudgetLineId());
        dispatchRepository.save(dispatch);
        ledger.post(tank, FuelStockMovement.Type.DISPATCH, req.litresDispensed().negate(), "DISPATCH", dispatch.getId(),
                req.recipientName());

        // FIX: backlog 5.1 — only when the dispatch actually went to a
        // vehicle. Dispatches to assets (req.assetId()) or external
        // customers (req.customerId()) have nothing to do with Fleet's
        // cost-per-km and correctly publish nothing.
        if (req.vehicleId() != null) {
            eventPublisher.publishEvent(FuelDispatchedToVehicleEvent.of(
                    tenantId, dispatch.getId(), req.vehicleId(),
                    req.litresDispensed(), req.pricePerLitre(),
                    req.dispatchedAt(), req.odometerReading(), dispatch.getCostPerLitreAtSale(),
                    req.projectId(), req.projectBudgetLineId()));
        }

        if (!wasLow && tank.isLow()) {
            notifyLowStock(tenantId, tank);
        }

        // FIX: backlog 5.3 — submits every dispatch to the engine with
        // its litres in metadata; a tenant with no rule configured gets
        // auto-approved (no behaviour change), a tenant who configures
        // a "dispatches above X litres" rule gets a real pending review
        // for large ones. The dispatch itself, and the tank's fuel
        // level, are completely unaffected either way — this is
        // deliberately a review record, not a gate. See
        // ApprovalRequestResponse queryable via
        // approvalFacade.getLatestRequestForEntity(tenantId, "fuel",
        // "DISPATCH", dispatch.getId()) for a UI to show review status
        // alongside the dispatch.
        submitDispatchForReview(tenantId, dispatch, actingUserId);

        log.info("Fuel dispatched tank={} litres={} to={}",
                tank.getName(), req.litresDispensed(),
                req.recipientName() != null ? req.recipientName() : req.vehicleId());
        return toDispatchResponse(dispatch);
    }

    /**
     * A supply run from a depot straight into a forecourt tank: ONE stock transfer, linked to the dispatch. The transfer moves the stock and posts the
     * ledger lines; the dispatch records the run (litres, levels, cost snapshot, review) and posts no stock line of its own, so nothing counts twice.
     * The forecourt must not also record a receipt for it (matching refuses). Different legal entities are an inter-entity transfer, which is not
     * built, so they are refused here; use a dispatch and a receipt for those.
     */
    private DispatchResponse dispatchIntoForecourtTank(TenantId tenantId, UUID tankId, DispatchFuelRequest req, UUID actingUserId) {
        if (req.destinationDepotId() == null) throw new IllegalArgumentException("Choose the forecourt the fuel is delivered to.");
        if (req.vehicleId() != null || req.assetId() != null || req.customerId() != null)
            throw new IllegalArgumentException("A delivery into a forecourt tank cannot also be issued to a vehicle, asset or customer.");
        FuelTank source = findActiveTank(tenantId, tankId);
        FuelTank dest = findActiveTank(tenantId, req.destinationTankId());
        var forecourt = depotRepository.findActiveById(tenantId, req.destinationDepotId())
                .orElseThrow(() -> new za.co.handyflow.platform.shared.ResourceNotFoundException("Depot", req.destinationDepotId().toString()));
        if (!req.destinationDepotId().equals(dest.getDepotId())) throw new IllegalArgumentException("That tank is not at the forecourt the fuel is delivered to.");
        if (req.destinationDepotId().equals(source.getDepotId())) throw new IllegalArgumentException("The destination is the depot the fuel leaves. Choose the forecourt it is delivered to.");
        if (!source.getFuelType().equalsIgnoreCase(dest.getFuelType()))
            throw new IllegalArgumentException("Cannot deliver " + source.getFuelType() + " into a " + dest.getFuelType() + " tank.");
        var fromDepot = source.getDepotId() == null ? null : depotRepository.findActiveById(tenantId, source.getDepotId()).orElse(null);
        if (fromDepot != null && fromDepot.getLegalEntityId() != null && forecourt.getLegalEntityId() != null && !fromDepot.getLegalEntityId().equals(forecourt.getLegalEntityId()))
            throw new IllegalArgumentException("These depots belong to different legal entities. That is an inter-entity transfer, which is not available yet. Record a dispatch and let the forecourt record a receipt.");
        boolean wasLow = source.isLow();
        var before = source.getCurrentLitres();
        // The transfer locks both tanks in a fixed order, enforces reservations and posts the ledger. A short tank refuses here, before anything is recorded.
        var moved = stockService.transfer(tenantId, new TransferRequest(tankId, req.destinationTankId(), req.litresDispensed(), "Supply run to " + forecourt.getName()));
        FuelTank tank = findActiveTankForUpdate(tenantId, tankId);
        FuelDispatch dispatch = FuelDispatch.create(tenantId, tankId, null, null, null, req.recipientName(), req.litresDispensed(), req.pricePerLitre(),
                req.dispatchedAt(), req.odometerReading(), req.hoursReading(), req.authorisedBy(), req.notes(), before, tank.getCurrentLitres());
        dispatch.recordCostSnapshot(tank.getCostPerLitreWac());
        dispatch.setDestinationDepot(req.destinationDepotId());
        dispatch.linkTransfer(moved.id());
        dispatchRepository.save(dispatch);
        if (!wasLow && tank.isLow()) notifyLowStock(tenantId, tank);
        submitDispatchForReview(tenantId, dispatch, actingUserId);
        log.info("Supply run dispatched tank={} litres={} to forecourt={} tank={} transfer={}", tank.getName(), req.litresDispensed(), forecourt.getName(), dest.getName(), moved.id());
        return toDispatchResponse(dispatch);
    }

    // ── Dip Readings ──────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Page<DipReadingResponse> getDipReadings(TenantId tenantId,
                                                   UUID tankId, Pageable pageable) {
        findActiveTank(tenantId, tankId);
        return dipRepository.findByTank(tenantId, tankId, pageable)
                .map(this::toDipResponse);
    }

    @Transactional
    public DipReadingResponse recordDipReading(TenantId tenantId, UUID tankId,
                                               DipReadingRequest req) {
        FuelTank tank = findActiveTank(tenantId, tankId);

        // A replay of a request the server already saved (the phone never saw the reply) returns that reading, not a second one.
        if (req.clientRequestId() != null) {
            var existing = dipRepository.findByClientRequest(tenantId, tankId, req.clientRequestId());
            if (existing.isPresent()) {
                log.info("Dip request {} for tank {} already saved; returning the first reading", req.clientRequestId(), tankId);
                return toDipResponse(existing.get());
            }
        }

        // Compare with what the book said when the dip was taken, not when it reached the server (an offline dip replayed hours later).
        Instant now = Instant.now();
        BigDecimal bookAtReading = FuelBookAt.needsLookup(req.readAt(), now)
                ? FuelBookAt.at(tank.getCurrentLitres(), tank.getCapacityLitres(), req.readAt(), now, ledger.movementsAfter(tenantId, tankId, req.readAt()))
                : tank.getCurrentLitres();
        DipReading dip = DipReading.create(tenantId, tankId, req.readAt(),
                req.actualLitres(), bookAtReading,
                req.readBy(), req.notes())
                .withClientRequestId(req.clientRequestId())
                .withRecordedBy(currentUserOrNull());
        dipRepository.save(dip);

        if (dip.hasNegativeVariance()) {
            FuelDipVariancePolicy.Action action = dipAction(dipLimits(tenantId, tank), dip);
            if (action == FuelDipVariancePolicy.Action.WITHIN_TOLERANCE) {
                log.info("Dip on tank={} is {}L below the book, inside the company's tolerance; recorded, no alert", tank.getName(), dip.getVarianceLitres().abs());
            } else {
                log.warn("NEGATIVE FUEL VARIANCE tank={} variance={}L — possible theft or leak",
                        tank.getName(), dip.getVarianceLitres());
                notifyNegativeVariance(tenantId, tank, dip, action == FuelDipVariancePolicy.Action.ALERT_WITH_SMS);
            }
        }

        return toDipResponse(dip);
    }

    /**
     * FIX: "no negative-variance (theft/leak) alert" gap — flagged as the audit's
     * highest-severity item. hasNegativeVariance() was already calculated and
     * logged server-side, but a genuine fuel theft or leak sat as a dashboard
     * badge someone had to go looking for rather than an urgent notification.
     * CRITICAL severity + SMS are both already the default for
     * FUEL_NEGATIVE_VARIANCE in the catalogue — nothing to configure here beyond
     * actually calling send().
     * <p>
     * Uses TenantAdminRecipients rather than a fuel-specific recipient list —
     * same reasoning as Fleet's compliance alerts: there's no dedicated "fuel
     * manager" role in this platform, so tenant admins are the right generic
     * catch-all for a site-security-relevant event like this.
     */
    /** Any value null means that limit is not set. */
    private record DipLimits(BigDecimal litres, BigDecimal pct, BigDecimal smsLitres, BigDecimal smsPct) {}

    /** The dip tolerance and SMS limit for a tank: what its depot has of its own, and the company's for the rest. */
    private DipLimits dipLimits(TenantId tenantId, FuelTank tank) {
        var cfg = dipSettings == null ? null : dipSettings.findByTenant(tenantId).orElse(null);
        DipLimits company = cfg == null ? new DipLimits(null, null, null, null) : new DipLimits(cfg.getDipToleranceLitres(), cfg.getDipTolerancePct(), cfg.getDipSmsLitres(), cfg.getDipSmsPct());
        if (settingOverrides == null || tank.getDepotId() == null) return company;
        var own = settingOverrides.of(tenantId, za.co.handyflow.platform.shared.ScopeFilter.Source.FUEL_DEPOT, tank.getDepotId(), FuelSettingsList.TOLERANCE_LITRES, FuelSettingsList.TOLERANCE_PCT, FuelSettingsList.SMS_LITRES, FuelSettingsList.SMS_PCT);
        return new DipLimits(SettingOverrides.pick(own, FuelSettingsList.TOLERANCE_LITRES, company.litres()), SettingOverrides.pick(own, FuelSettingsList.TOLERANCE_PCT, company.pct()),
                SettingOverrides.pick(own, FuelSettingsList.SMS_LITRES, company.smsLitres()), SettingOverrides.pick(own, FuelSettingsList.SMS_PCT, company.smsPct()));
    }

    /** With no limit set every shortfall alerts and goes by SMS. */
    private static FuelDipVariancePolicy.Action dipAction(DipLimits l, DipReading dip) {
        return FuelDipVariancePolicy.classify(dip.getVarianceLitres().abs(), dip.getCalculatedLitres(), l.litres(), l.pct(), l.smsLitres(), l.smsPct());
    }

    private void notifyNegativeVariance(TenantId tenantId, FuelTank tank, DipReading dip, boolean sms) {
        pushDipVariance(tenantId, tank, dip);
        List<Recipient> recipients = tenantAdminRecipients.resolveTenantAdmins(tenantId);
        if (recipients.isEmpty()) return;

        notificationService.send(NotificationRequest.builder()
                .tenantId(tenantId)
                .type(NotificationType.FUEL_NEGATIVE_VARIANCE)
                // Above the company's SMS limit (or none set): in-app, email and SMS. Smaller, but above tolerance: in-app and email.
                .channels(sms ? NotificationType.FUEL_NEGATIVE_VARIANCE.defaultChannels()
                        : java.util.Set.of(za.co.handyflow.platform.notifications.domain.model.NotificationChannel.IN_APP, za.co.handyflow.platform.notifications.domain.model.NotificationChannel.EMAIL))
                .title("Fuel shortfall detected: " + tank.getName())
                .message("A dip reading on " + tank.getName() + " came in "
                        + dip.getVarianceLitres().abs() + "L below the calculated book level — "
                        + "possible theft or leak. Review the tank's reconciliation history.")
                .actionUrl("/fuel/tanks/" + tank.getId())
                .sourceModule("fuel")
                .sourceEntityId(dip.getId().toString())
                .recipients(recipients)
                .build());
    }

    /** Push to the people chosen for tank dip alerts (topic DIP_VARIANCE, separate from delivery variances; administrators by default). Each dip reading once. Never fails the reading. */
    private void pushDipVariance(TenantId tenantId, FuelTank tank, DipReading dip) {
        try {
            List<UUID> to = alertRecipients.recipientsFor(tenantId, FuelAlertRecipientService.DIP_VARIANCE).stream().map(Recipient::userId).filter(java.util.Objects::nonNull).toList();
            pushEvents.publish(tenantId, FuelPushEventService.DIP_VARIANCE, "DIP:" + dip.getId(), to, "Fuel shortfall: " + tank.getName(),
                    "A dip reading came in below the book level. Open the tank to review.", java.util.Map.of("screen", "TankDetail", "tankId", String.valueOf(tank.getId())));
        } catch (RuntimeException e) { log.warn("Dip variance push failed: {}", e.toString()); }
    }

    /**
     * FIX: "no low-tank-stock alert" gap. isLow() is a derived state (≤20% full),
     * not a discrete event, and a brand-new tank starts at 0% — which is
     * technically "low" — so this can't just fire on isLow() being true. It's
     * edge-triggered instead: callers pass the tank only when it has just
     * crossed INTO low state on this exact call (wasLow=false beforehand, true
     * after removing stock), so it fires once per drop-below-threshold rather
     * than on tank creation or on every subsequent dispatch while still low.
     */
    private void notifyLowStock(TenantId tenantId, FuelTank tank) {
        // Audit E1: the alert must never fail or roll back the receipt/dispatch that triggered it. Values are read
        // now; the send runs after the main action commits, in its own transaction.
        String tankName = tank.getName();
        String tankId = tank.getId().toString();
        String message = tankName + " is now at " + tank.getFillPercentage()
                + "% (" + tank.getCurrentLitres() + "L of " + tank.getCapacityLitres()
                + "L capacity) — below the low-stock threshold. Consider scheduling a refill.";
        Runnable send = () -> {
            List<Recipient> recipients = tenantAdminRecipients.resolveTenantAdmins(tenantId);
            if (recipients.isEmpty()) return;
            notificationService.send(NotificationRequest.builder()
                    .tenantId(tenantId)
                    .type(NotificationType.FUEL_TANK_LOW)
                    .title("Low fuel: " + tankName)
                    .message(message)
                    .actionUrl("/fuel/tanks/" + tankId)
                    .sourceModule("fuel")
                    .sourceEntityId(tankId)
                    .recipients(recipients)
                    .build());
        };
        if (afterCommit != null) {
            afterCommit.run("Low-stock alert for tank " + tankId, send);
            return;
        }
        send.run();   // unit tests without the helper keep the old inline behaviour
    }

    // ── Deliveries ────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Page<DeliveryResponse> getDeliveries(TenantId tenantId,
                                                String status, Pageable pageable) { return getDeliveries(tenantId, status, null, pageable); }

    @Transactional(readOnly = true)
    public Page<DeliveryResponse> getDeliveries(TenantId tenantId, String status, Set<UUID> allowedTankIds, Pageable pageable) {
        if (allowedTankIds != null && allowedTankIds.isEmpty()) return Page.empty(pageable);
        boolean all = status == null || status.isBlank();
        var page = allowedTankIds == null
                ? (all ? deliveryRepository.findAllActive(tenantId, pageable) : deliveryRepository.findByStatus(tenantId, status.toUpperCase(), pageable))
                : (all ? deliveryRepository.findActiveForTanks(tenantId, allowedTankIds, pageable) : deliveryRepository.findByStatusForTanks(tenantId, status.toUpperCase(), allowedTankIds, pageable));
        return page.map(this::toDeliveryResponse);
    }

    @Transactional
    public DeliveryResponse scheduleDelivery(TenantId tenantId,
                                             CreateDeliveryRequest req) {
        findActiveTank(tenantId, req.tankId());
        requireCustomer(tenantId, req.customerId());
        UUID customerId = req.customerId();
        FuelCustomerSite site = null;
        if (req.siteId() != null) {
            final FuelCustomerSite found = siteRepository.findActiveById(tenantId, req.siteId())
                    .orElseThrow(() -> new ResourceNotFoundException("Delivery site", req.siteId().toString()));
            site = found;
            FuelCustomerAccount siteAccount = accountRepository.findActiveById(tenantId, found.getAccountId())
                    .orElseThrow(() -> new ResourceNotFoundException("Customer account", found.getAccountId().toString()));
            if (customerId != null && !customerId.equals(siteAccount.getCrmCustomerId())) {
                throw new IllegalArgumentException("That delivery site belongs to a different customer.");
            }
            customerId = siteAccount.getCrmCustomerId();
        }
        requireNotOnCreditHold(tenantId, customerId);
        FuelDelivery delivery = FuelDelivery.create(tenantId, req.tankId(),
                customerId, req.deliveryAddress(), req.fuelType(),
                req.litresOrdered(), req.pricePerLitre(), req.scheduledAt(),
                req.driverName(), req.vehicleReg());
        if (site != null) delivery.assignSite(site.getId());
        deliveryRepository.save(delivery);
        log.info("Delivery scheduled tenant={} litres={} fuelType={}",
                tenantId, req.litresOrdered(), req.fuelType());
        return toDeliveryResponse(delivery);
    }


    // ── Helpers ───────────────────────────────────────────────────────────────

    private FuelTank findActiveTankForUpdate(TenantId tenantId, UUID id) {
        return FuelScopeGuard.tank(scope, tankRepository.findActiveByIdForUpdate(tenantId, id)
                .orElseThrow(() -> new ResourceNotFoundException("Tank", id.toString())));
    }

    private void requireSupplier(TenantId tenantId, UUID supplierId) {
        if (supplierId != null && supplierRepository.findActiveById(tenantId, supplierId).isEmpty()) {
            throw new ResourceNotFoundException("Supplier", supplierId.toString());
        }
    }

    /** Fuel is not sent to a customer whose account is on credit hold; release the hold first (an authorised act). */
    private void requireNotOnCreditHold(TenantId tenantId, UUID customerId) {
        if (customerId == null) return;
        accountRepository.findByCrmCustomerId(tenantId, customerId)
                .filter(FuelCustomerAccount::isCreditHold)
                .ifPresent(a -> {
                    throw new IllegalStateException("This customer is on credit hold"
                            + (a.getCreditHoldReason() != null ? " (" + a.getCreditHoldReason() + ")" : "")
                            + ". Release the hold before sending fuel.");
                });
    }

    private void requireCustomer(TenantId tenantId, UUID customerId) {
        if (customerId != null && !crmFacade.customerExists(tenantId, customerId)) {
            throw new ResourceNotFoundException("Customer", customerId.toString());
        }
    }

    // ── Delivery lifecycle and reversals (Stage 0 correction path) ───────────

    @Transactional
    public DeliveryResponse dispatchDelivery(TenantId tenantId, UUID deliveryId,
                                             DispatchDeliveryRequest req) {
        FuelDelivery d = FuelScopeGuard.delivery(scope, deliveryRepository.findActiveByIdForUpdate(tenantId, deliveryId)
                .orElseThrow(() -> new ResourceNotFoundException("Delivery", deliveryId.toString())));
        requireNotOnCreditHold(tenantId, d.getCustomerId());
        d.dispatch(req.driverName().trim(), req.vehicleReg().trim());
        deliveryRepository.save(d);
        return toDeliveryResponse(d);
    }

    /** Records what was loaded onto the tanker and the seals fitted (before or while it is on the road). */
    @Transactional
    public DeliveryResponse recordLoading(TenantId tenantId, UUID deliveryId, LoadingRequest req) {
        FuelDelivery d = FuelScopeGuard.delivery(scope, deliveryRepository.findActiveByIdForUpdate(tenantId, deliveryId)
                .orElseThrow(() -> new ResourceNotFoundException("Delivery", deliveryId.toString())));
        d.recordLoading(req.loadedLitres(), req.sealNumbers());
        deliveryRepository.save(d);
        return toDeliveryResponse(d);
    }

    @Transactional(readOnly = true)
    public java.util.List<DeliveryResponse> deliveriesForOrder(TenantId tenantId, UUID orderId) {
        return deliveryRepository.findByOrder(tenantId, orderId).stream().map(this::toDeliveryResponse).toList();
    }

    /** One delivery as the API shows it (used by the transport service). */
    public DeliveryResponse toResponse(FuelDelivery d) { return toDeliveryResponse(d); }

    @Transactional(readOnly = true)
    public DeliveryResponse deliveriesForOrderOrSelf(TenantId tenantId, UUID deliveryId) {
        return deliveryRepository.findActiveById(tenantId, deliveryId).map(this::toDeliveryResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Delivery", deliveryId.toString()));
    }

    /** Ties a freshly scheduled delivery to its order (same transaction as the scheduling). */
    @Transactional
    public void attachToOrder(TenantId tenantId, UUID deliveryId, UUID orderId) {
        FuelDelivery d = deliveryRepository.findActiveById(tenantId, deliveryId)
                .orElseThrow(() -> new ResourceNotFoundException("Delivery", deliveryId.toString()));
        d.assignOrder(orderId);
        deliveryRepository.save(d);
    }

    @Transactional
    public DeliveryResponse cancelDelivery(TenantId tenantId, UUID deliveryId) {
        FuelDelivery d = FuelScopeGuard.delivery(scope, deliveryRepository.findActiveByIdForUpdate(tenantId, deliveryId)
                .orElseThrow(() -> new ResourceNotFoundException("Delivery", deliveryId.toString())));
        d.cancel();
        deliveryRepository.save(d);
        return toDeliveryResponse(d);
    }

    @Transactional
    public DeliveryResponse reverseDelivery(TenantId tenantId, UUID deliveryId,
                                            ReverseRequest req, UUID actingUserId) {
        FuelDelivery d = FuelScopeGuard.delivery(scope, deliveryRepository.findActiveByIdForUpdate(tenantId, deliveryId)
                .orElseThrow(() -> new ResourceNotFoundException("Delivery", deliveryId.toString())));
        if (!"DELIVERED".equals(d.getStatus())) {
            throw new IllegalStateException("Only a completed delivery can be reversed (this one is "
                    + d.getStatus().toLowerCase().replace('_', ' ') + ").");
        }
        if (d.isInvoiceLocked()) {
            throw new IllegalStateException("This delivery has been invoiced"
                    + (d.getInvoiceNumber() != null ? " (" + d.getInvoiceNumber() + ")" : "")
                    + ". Credit the invoice in Invoicing first, then reverse the delivery.");
        }
        FuelTank tank = findActiveTankForUpdate(tenantId, d.getTankId());
        tank.restoreStock(d.getLitresDelivered());
        tankRepository.save(tank);
        d.reverse(actingUserId, req.reason().trim());
        deliveryRepository.save(d);
        ledger.post(tank, FuelStockMovement.Type.REVERSAL, d.getLitresDelivered(), "DELIVERY", d.getId(), req.reason().trim());
        if (d.getOrderId() != null) orderFulfilment.resync(tenantId, d.getOrderId());
        log.info("Delivery reversed id={} litres={} by={}", deliveryId, d.getLitresDelivered(), actingUserId);
        return toDeliveryResponse(d);
    }

    @Transactional
    public DispatchResponse reverseDispatch(TenantId tenantId, UUID dispatchId,
                                            ReverseRequest req, UUID actingUserId) {
        FuelDispatch d = dispatchRepository.findActiveById(tenantId, dispatchId)
                .orElseThrow(() -> new ResourceNotFoundException("Dispatch", dispatchId.toString()));
        if (d.isReversed()) throw new IllegalStateException("This dispatch has already been reversed.");
        if (d.isDeliveredByTransfer()) {
            // The transfer put the fuel into the forecourt tank: take it back out and return it to the supplying tank, then mark the run reversed.
            stockService.reverseTransfer(tenantId, d.getTransferId(), req.reason().trim());
            d.reverse(actingUserId, req.reason().trim());
            dispatchRepository.save(d);
            log.info("Supply run reversed id={} litres={} transfer={}", dispatchId, d.getLitresDispensed(), d.getTransferId());
            return toDispatchResponse(d);
        }
        FuelTank tank = findActiveTankForUpdate(tenantId, d.getTankId());
        tank.restoreStock(d.getLitresDispensed());
        tankRepository.save(tank);
        d.reverse(actingUserId, req.reason().trim());
        dispatchRepository.save(d);
        ledger.post(tank, FuelStockMovement.Type.REVERSAL, d.getLitresDispensed(), "DISPATCH", d.getId(), req.reason().trim());
        // Fleet took a fill-up from this dispatch; tell it to take it back out (audit E5).
        if (d.getVehicleId() != null) {
            eventPublisher.publishEvent(za.co.handyflow.platform.fuel.FuelDispatchReversedEvent.of(tenantId, d.getId(), d.getVehicleId()));
        }
        log.info("Dispatch reversed id={} litres={} by={}", dispatchId, d.getLitresDispensed(), actingUserId);
        return toDispatchResponse(d);
    }

    @Transactional
    public ReceiptResponse reverseReceipt(TenantId tenantId, UUID receiptId,
                                          ReverseRequest req, UUID actingUserId) {
        FuelReceipt r = receiptRepository.findActiveById(tenantId, receiptId)
                .orElseThrow(() -> new ResourceNotFoundException("Receipt", receiptId.toString()));
        FuelTank tank = findActiveTankForUpdate(tenantId, r.getTankId());
        if (r.isReversed()) throw new IllegalStateException("This receipt has already been reversed.");
        if (tank.getCurrentLitres().compareTo(r.getLitresReceived()) < 0) {
            throw new IllegalStateException("Cannot reverse this receipt: the tank holds "
                    + tank.getCurrentLitres() + "L but " + r.getLitresReceived()
                    + "L would be removed. Some of that fuel has already been used.");
        }
        ledger.requireUnreserved(tank, r.getLitresReceived(), java.math.BigDecimal.ZERO);
        // Once the supplier's invoice for this receipt is approved for payment, reversing the receipt would leave the payable standing with nothing received.
        if (supplierInvoiceLinks != null && supplierInvoiceLinks.countApprovedFor(tenantId, r.getId()) > 0) {
            throw new IllegalStateException("Cannot reverse this receipt: it is matched to an approved supplier invoice. Reject or credit that invoice first.");
        }
        java.math.BigDecimal levelBeforeReversal = tank.getCurrentLitres(), wacBefore = tank.getCostPerLitreWac();
        tank.removeReceiptStock(r.getLitresReceived(), r.landedPricePerLitre());
        if (FuelWacRules.couldNotUnwind(levelBeforeReversal, wacBefore, r.getLitresReceived(), r.landedPricePerLitre())) {
            log.warn("Receipt {} reversed but the tank's average cost {} could not be unwound (later receipts moved it); cost left as it was", receiptId, wacBefore);
        }
        tankRepository.save(tank);
        r.reverse(actingUserId, req.reason().trim());
        receiptRepository.save(r);
        if (r.getPurchaseOrderId() != null) purchasing.resync(tenantId, r.getPurchaseOrderId());
        ledger.post(tank, FuelStockMovement.Type.REVERSAL, r.getLitresReceived().negate(), "RECEIPT", r.getId(), req.reason().trim());
        log.info("Receipt reversed id={} litres={} by={}", receiptId, r.getLitresReceived(), actingUserId);
        return toReceiptResponse(r);
    }

    private FuelTank findActiveTank(TenantId tenantId, UUID id) {
        return tankRepository.findActiveById(tenantId, id)
                .orElseThrow(() -> new ResourceNotFoundException("Tank", id.toString()));
    }

    private TankResponse toTankResponse(FuelTank t) {
        return new TankResponse(t.getId(), t.getName(), t.getFuelType(),
                t.getCapacityLitres(), t.getCurrentLitres(),
                t.getFillPercentage(), t.isLow(), t.getLocation(), t.getCreatedAt(),
                t.getLowThresholdPct());
    }

    private SupplierResponse toSupplierResponse(FuelSupplier s) {
        return new SupplierResponse(s.getId(), s.getName(), s.getContactName(),
                s.getContactPhone(), s.getContactEmail(),
                s.getAccountNumber(), s.getCreatedAt(), s.getApprovalStatus(), s.getStatusReason());
    }

    private ReceiptResponse toReceiptResponse(FuelReceipt r) {
        return new ReceiptResponse(r.getId(), r.getTankId(), r.getSupplierId(),
                r.getLitresReceived(), r.getPricePerLitre(), r.getTotalCost(),
                r.getReceivedAt(), r.getDeliveryNote(), r.getInvoiceRef(),
                r.getLevelBefore(), r.getLevelAfter(), r.getCreatedAt(),
                r.getReversedAt(), r.getReversalReason(),
                r.getFreightAmount(), r.getFreightNote(), r.landedPricePerLitre());
    }

    private DispatchResponse toDispatchResponse(FuelDispatch d) {
        return new DispatchResponse(d.getId(), d.getTankId(), d.getVehicleId(),
                d.getAssetId(), d.getCustomerId(), d.getRecipientName(),
                d.getLitresDispensed(), d.getPricePerLitre(), d.getDispatchedAt(),
                d.getOdometerReading(), d.getHoursReading(), d.getAuthorisedBy(),
                d.getLevelBefore(), d.getLevelAfter(), d.getCreatedAt(),
                d.getReversedAt(), d.getReversalReason(), d.getDestinationDepotId(), d.getTransferId(), d.getCostPerLitreAtSale());
    }

    private DipReadingResponse toDipResponse(DipReading d) {
        return new DipReadingResponse(d.getId(), d.getTankId(), d.getReadAt(),
                d.getActualLitres(), d.getCalculatedLitres(), d.getVarianceLitres(),
                d.hasNegativeVariance(), d.getReadBy(), d.getCreatedAt());
    }

    private DeliveryResponse toDeliveryResponse(FuelDelivery d) {
        return new DeliveryResponse(
                d.getId(), d.getTankId(), d.getCustomerId(),
                d.getDeliveryAddress(), d.getFuelType(),
                d.getLitresOrdered(), d.getLitresDelivered(),
                d.getPricePerLitre(), d.getTotalAmount(),
                d.getStatus(), d.getScheduledAt(), d.getDeliveredAt(),
                d.getDriverName(), d.getVehicleReg(),
                d.getReceiverName(), d.getReceiverIdBadge(),
                d.getMeterReadingStart(), d.getMeterReadingEnd(),
                d.getReceiptNumber(), d.getReceiptGeneratedAt(),
                d.isSignedOnBehalf(), d.getOnBehalfOf(),
                d.getCreatedAt(),
                d.getReversedAt(), d.getReversalReason(),
                d.getSiteId(),
                d.getOrderId(), d.getLoadedLitres(), d.getSealNumbers(),
                d.getInvoiceState(), d.getInvoiceId(), d.getInvoiceNumber(), d.getInvoiceError(),
                d.getTankerId(), d.getDriverEmployeeId(),
                d.getWindowStart(), d.getWindowEnd(), d.getFailedAttempts(),
                d.getRouteId(), d.getRouteSequence()
        );
    }

    @Transactional
    public DeliveryResponse completeDelivery(TenantId tenantId, UUID deliveryId,
                                             CompleteDeliveryRequest req) {
        FuelDelivery delivery = FuelScopeGuard.delivery(scope, deliveryRepository
                .findActiveByIdForUpdate(tenantId, deliveryId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Delivery", deliveryId.toString()
                )));
        // Stage 3: a retry of the SAME request (same client id) returns what happened the first time.
        if (req.clientRequestId() != null && req.clientRequestId().equals(delivery.getCompletionRequestId())
                && "DELIVERED".equals(delivery.getStatus())) {
            log.info("Delivery {} already completed by request {}; returning the first result", deliveryId, req.clientRequestId());
            return toDeliveryResponse(delivery);
        }
        // Stage 0: refuse a repeat completion BEFORE touching the tank,
        // so a retry can never deduct stock twice.
        if (!"SCHEDULED".equals(delivery.getStatus()) && !"IN_TRANSIT".equals(delivery.getStatus())) {
            throw new IllegalStateException("Cannot complete a delivery that is "
                    + delivery.getStatus().toLowerCase().replace('_', ' ') + ".");
        }

        FuelTank tank = findActiveTankForUpdate(tenantId, delivery.getTankId());
        boolean wasLow = tank.isLow();
        // A delivery may use what it reserved itself, but not what is reserved for others.
        var ownReservations = new java.util.ArrayList<>(ledger.ownReservations(tenantId, tank.getId(), "DELIVERY", delivery.getId()));
        if (delivery.getOrderId() != null) {
            ownReservations.addAll(ledger.ownReservations(tenantId, tank.getId(), "ORDER", delivery.getOrderId()));
        }
        ledger.requireUnreserved(tank, req.litresDelivered(), ledger.total(ownReservations));
        tank.removeStock(req.litresDelivered());
        tankRepository.save(tank);

        // Audit P0-1/P0-3: the signature image goes to evidence storage; the row keeps "evidence:<id>".
        // A URL or a non-image is refused here, before the delivery is marked complete.
        String signatureRef = signatureStore.store(tenantId, delivery, req.receiverSignatureUrl(), currentUserOrNull());
        delivery.complete(
                req.litresDelivered(), req.receiverName(),
                req.receiverIdBadge(), req.meterReadingStart(),
                req.meterReadingEnd(), req.signedOnBehalf(),
                req.onBehalfOf(), signatureRef
        );
        // Fuel cost/margin engine — see FuelDelivery.recordCostSnapshot()'s
        // own comment for why this is a separate call rather than a
        // parameter on complete() above.
        delivery.recordCostSnapshot(tank.getCostPerLitreWac());
        delivery.recordCompletionRequest(req.clientRequestId());

        delivery.assignReceiptNumber(receiptNumberGenerator.generate(tenantId));
        deliveryRepository.save(delivery);
        ledger.post(tank, FuelStockMovement.Type.DELIVERY, req.litresDelivered().negate(), "DELIVERY", delivery.getId(),
                delivery.getReceiptNumber());
        ledger.consume(ownReservations);
        if (delivery.getOrderId() != null) orderFulfilment.resync(tenantId, delivery.getOrderId());

        if (!wasLow && tank.isLow()) {
            notifyLowStock(tenantId, tank);
        }

        log.info("Delivery completed id={} receipt={} litres={} receiver={} onBehalf={}",
                deliveryId, delivery.getReceiptNumber(),
                req.litresDelivered(), req.receiverName(),
                Boolean.TRUE.equals(req.signedOnBehalf()) ? req.onBehalfOf() : "N/A");

        return toDeliveryResponse(delivery);
    }

    @Transactional
    public SupplierResponse updateSupplier(TenantId tenantId, UUID supplierId,
                                           CreateSupplierRequest req) {
        FuelSupplier supplier = supplierRepository.findActiveById(tenantId, supplierId)
                .orElseThrow(() -> new ResourceNotFoundException("Supplier", supplierId.toString()));

        supplier.update(req.name(), req.contactName(), req.contactPhone(),
                req.contactEmail(), req.accountNumber());
        supplierRepository.save(supplier);
        log.info("Updated supplier={} tenant={}", supplierId, tenantId);
        return toSupplierResponse(supplier);
    }

    /**
     * FIX: backlog 5.3. See dispatchFuel()'s own call-site comment for
     * the full rationale.
     */
    private void submitDispatchForReview(TenantId tenantId, FuelDispatch dispatch, UUID actingUserId) {
        // Audit E1: this used to run inside the dispatch transaction. The approvals engine is @Transactional, so
        // when it threw it marked the whole transaction rollback-only, and the catch below could not save the
        // dispatch: the operator got a 500 after the fuel had left the tank. It now runs after the dispatch has
        // committed, in its own transaction. Without the helper (a unit test) it runs inline as before.
        UUID dispatchId = dispatch.getId();
        double litres = dispatch.getLitresDispensed().doubleValue();
        Runnable submit = () -> approvalFacade.submit(tenantId, "fuel", "DISPATCH", dispatchId, actingUserId,
                java.util.Map.of("litresDispensed", litres));
        if (afterCommit != null) {
            afterCommit.run("Submitting dispatch " + dispatchId + " for review", submit);
            return;
        }
        try {
            submit.run();
        } catch (Exception e) {
            log.error("[Fuel] Failed to submit dispatch={} for review, tenant={}: {}", dispatchId, tenantId, e.getMessage(), e);
        }
    }
}