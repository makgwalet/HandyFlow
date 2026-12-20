package za.co.handyflow.platform.pos.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.pos.domain.model.PosSettings;
import za.co.handyflow.platform.pos.domain.repository.PosSettingsRepository;
import za.co.handyflow.platform.pos.dto.PosSettingsResponse;
import za.co.handyflow.platform.pos.dto.PosSetupDtos;
import za.co.handyflow.platform.pos.dto.UpdatePosSettingsRequest;
import za.co.handyflow.platform.shared.BusinessException;
import za.co.handyflow.platform.shared.TenantId;

@Service
@RequiredArgsConstructor
public class PosSettingsService {

    private final PosSettingsRepository settingsRepo;
    private final PosSettingsAuditLog auditLog;

    // Lazy-create on first read/write — avoids needing a hook into module
    // activation just to seed one row of sane defaults. Every existing
    // tenant, and every new one, gets defaults() the first time anything
    // asks — same "create on first miss" shape as HrService's leave
    // balance seeding.
    @Transactional
    public PosSettings getOrCreate(TenantId tenantId) {
        return settingsRepo.findByTenantId(tenantId)
                .orElseGet(() -> settingsRepo.save(PosSettings.defaults(tenantId)));
    }

    @Transactional(readOnly = true)
    public PosSettingsResponse getSettings(TenantId tenantId) {
        return toResponse(getOrCreate(tenantId));
    }

    @Transactional
    public PosSettingsResponse updateSettings(TenantId tenantId, UpdatePosSettingsRequest req) {
        PosSettings s = getOrCreate(tenantId);
        java.util.Map<String, String> before = snapshot(toResponse(s));
        s.update(req.cashVarianceToleranceAmount(), req.cashVarianceTolerancePct(),
                req.cashVarianceCriticalAmount(), req.cashVarianceCriticalPct());
        s.updateAccurateCashUp(req.accurateCashUp());
        s.updateLedger(req.glCashAccountCode(), req.glRevenueAccountCode(), req.glVatAccountCode(), req.netRefundsInLedger());
        s.updateRefundLimit(req.enforceRefundLimit(), req.maxRefundWithoutManager());
        s.updatePriceControl(req.enforcePriceControl(), req.maxDiscountPctWithoutOverride());
        s.updateStoreReceipts(req.storeReceipts());
        s.updateAllowNegativeStock(req.allowNegativeStock());
        s.updateRecordPayments(req.recordPayments());
        s.updateCashMovements(req.cashMovements());
        s.updateExchanges(req.exchanges());
        s.updateRestrictVoucherTender(req.restrictVoucherTender());
        s.updateAutoRetry(req.autoRetryPosting(), req.autoRetryMaxAttempts(), req.autoRetryGapMinutes());
        s.updateJournalOnShiftDate(req.journalOnShiftDate());
        s.updateUseCompanyVat(req.useCompanyVat());
        s.updatePricesIncludeVat(req.pricesIncludeVat());
        s.updateRequireCustomerForAccount(req.requireCustomerForAccount());
        s.updateInvoiceAccountSales(req.invoiceAccountSales());
        settingsRepo.save(s);
        PosSettingsResponse now = toResponse(s);
        auditLog.record(tenantId, PosSetupRules.diff(before, snapshot(now)), "SETTINGS");
        return now;
    }

    private PosSettingsResponse toResponse(PosSettings s) {
        return new PosSettingsResponse(s.getCashVarianceToleranceAmount(), s.getCashVarianceTolerancePct(),
                s.getCashVarianceCriticalAmount(), s.getCashVarianceCriticalPct(),
                s.isEnforcePriceControl(), s.isAccurateCashUp(),
                s.getGlCashAccountCode(), s.getGlRevenueAccountCode(), s.getGlVatAccountCode(), s.isNetRefundsInLedger(),
                s.isEnforceRefundLimit(), s.getMaxRefundWithoutManager(), s.getMaxDiscountPctWithoutOverride(),
                s.isStoreReceipts(), s.isAllowNegativeStock(), s.getStockSource(), s.isMultiTill(), s.isRecordPayments(), s.isCashMovements(), s.isExchanges(), s.isRestrictVoucherTender(),
                s.isAutoRetryPosting(), s.getAutoRetryMaxAttempts(), s.getAutoRetryGapMinutes(), s.isJournalOnShiftDate(), s.isUseCompanyVat(), s.isPricesIncludeVat(), s.isRequireCustomerForAccount(), s.isInvoiceAccountSales(), s.isSetupConfirmed());
    }

    // ── POS-2: setup checklist, safe profile, history ─────────────────────────────

    /** Every setting as text, in the response's own order. Built from the response record so a new setting is audited without a second list. */
    static java.util.Map<String, String> snapshot(PosSettingsResponse r) {
        java.util.Map<String, String> m = PosSetupRules.ordered();
        try {
            for (var c : PosSettingsResponse.class.getRecordComponents()) {
                if ("setupConfirmed".equals(c.getName())) continue;
                Object v = c.getAccessor().invoke(r);
                m.put(c.getName(), v == null ? null : v instanceof java.math.BigDecimal b ? b.stripTrailingZeros().toPlainString() : String.valueOf(v));
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot read POS settings", e);
        }
        return m;
    }

    private static PosSetupRules.Flags flags(PosSettings s) {
        return new PosSetupRules.Flags(s.isEnforcePriceControl(), s.getMaxDiscountPctWithoutOverride(), s.isEnforceRefundLimit(), s.getMaxRefundWithoutManager(),
                s.isAccurateCashUp(), s.isRecordPayments(), s.isNetRefundsInLedger(), s.isRestrictVoucherTender(), s.isRequireCustomerForAccount(),
                s.isUseCompanyVat(), s.isInvoiceAccountSales(), s.getGlCashAccountCode(), s.getGlRevenueAccountCode(), s.getGlVatAccountCode());
    }

    private PosSetupDtos.Checklist checklistOf(PosSettings s) {
        var items = PosSetupRules.checklist(flags(s));
        return new PosSetupDtos.Checklist(s.isSetupConfirmed(), PosSetupRules.blockers(items).isEmpty(),
                items.stream().map(i -> new PosSetupDtos.ChecklistItem(i.key(), i.label(), i.ok(), i.blocking(), i.detail())).toList());
    }

    /** Makes sure the settings row exists (a new business gets the safe profile). */
    @Transactional
    public void ensureRow(TenantId tenantId) { getOrCreate(tenantId); }

    @Transactional
    public PosSetupDtos.Checklist checklist(TenantId tenantId) {
        return checklistOf(getOrCreate(tenantId));
    }

    /** An owner confirms the checklist. Refused while any blocking item is wrong. */
    @Transactional
    public PosSetupDtos.Checklist confirmSetup(TenantId tenantId) {
        PosSettings s = getOrCreate(tenantId);
        if (s.isSetupConfirmed()) return checklistOf(s);
        String problem = PosSetupRules.confirmProblem(PosSetupRules.checklist(flags(s)));
        if (problem != null) throw new BusinessException(problem);
        s.confirmSetup();
        settingsRepo.save(s);
        auditLog.record(tenantId, java.util.List.of(new PosSetupRules.Change("setupConfirmed", "false", "true")), "SETUP");
        return checklistOf(s);
    }

    /** For a business that already trades: switch the protections on in one step. Each change is in the history. */
    @Transactional
    public PosSettingsResponse applySafeProfile(TenantId tenantId) {
        PosSettings s = getOrCreate(tenantId);
        java.util.Map<String, String> before = snapshot(toResponse(s));
        s.applySafeProfile();
        settingsRepo.save(s);
        PosSettingsResponse now = toResponse(s);
        auditLog.record(tenantId, PosSetupRules.diff(before, snapshot(now)), "SAFE_PROFILE");
        return now;
    }

    @Transactional(readOnly = true)
    public java.util.List<PosSetupDtos.SettingChange> history(TenantId tenantId, int limit) {
        return auditLog.history(tenantId, limit);
    }

    /**
     * True when this business has not confirmed its setup, so a sale must wait. A business with no settings row yet is new
     * (V1436 gave every trading business a row), so the row is made now, with the safe profile. False for an existing business.
     */
    @Transactional
    public boolean setupPending(TenantId tenantId) {
        return !getOrCreate(tenantId).isSetupConfirmed();
    }

    /** Read-only: a tenant with no settings row yet has price control off. Never creates the row. */
    @Transactional(readOnly = true)
    public PriceControl priceControl(TenantId tenantId) {
        return settingsRepo.findByTenantId(tenantId)
                .map(s -> new PriceControl(s.isEnforcePriceControl(), s.getMaxDiscountPctWithoutOverride()))
                .orElse(PriceControl.OFF);
    }

    /** Read-only: the refund limit for sellers without manager rights, or null when no limit is set (the old behaviour). */
    @Transactional(readOnly = true)
    public java.math.BigDecimal refundLimit(TenantId tenantId) {
        return settingsRepo.findByTenantId(tenantId)
                .filter(PosSettings::isEnforceRefundLimit).map(PosSettings::getMaxRefundWithoutManager).orElse(null);
    }

    /** Used by the stock cut-over only; the settings screen cannot change the stock source. */
    @Transactional
    public void setStockSource(TenantId tenantId, String source) {
        PosSettings s = getOrCreate(tenantId);
        s.changeStockSource(source);
        settingsRepo.save(s);
    }

    /** Used by the till service only; the settings screen cannot change this. */
    @Transactional
    public void setMultiTill(TenantId tenantId, boolean on) {
        PosSettings s = getOrCreate(tenantId);
        s.changeMultiTill(on);
        settingsRepo.save(s);
    }

    /** Read-only: false (dated the day of posting, as before) for a tenant with no settings row. */
    @Transactional(readOnly = true)
    public boolean journalOnShiftDate(TenantId tenantId) {
        return settingsRepo.findByTenantId(tenantId).map(PosSettings::isJournalOnShiftDate).orElse(false);
    }

    /** Read-only: false (no invoice is raised for a sale on account) for a tenant with no settings row. */
    @Transactional(readOnly = true)
    public boolean invoiceAccountSales(TenantId tenantId) {
        return settingsRepo.findByTenantId(tenantId).map(PosSettings::isInvoiceAccountSales).orElse(false);
    }

    /** Read-only: false (an account sale needs nothing, as before) for a tenant with no settings row. */
    @Transactional(readOnly = true)
    public boolean requireCustomerForAccount(TenantId tenantId) {
        return settingsRepo.findByTenantId(tenantId).map(PosSettings::isRequireCustomerForAccount).orElse(false);
    }

    /** Read-only: false (prices entered without VAT, as before) for a tenant with no settings row. */
    @Transactional(readOnly = true)
    public boolean pricesIncludeVat(TenantId tenantId) {
        return settingsRepo.findByTenantId(tenantId).map(PosSettings::isPricesIncludeVat).orElse(false);
    }

    /** Read-only: false (the item's own rate, as before) for a tenant with no settings row. */
    @Transactional(readOnly = true)
    public boolean useCompanyVat(TenantId tenantId) {
        return settingsRepo.findByTenantId(tenantId).map(PosSettings::isUseCompanyVat).orElse(false);
    }

    /** The automatic-retry choice. Never "on" without both numbers: a half-set rule does nothing. */
    public record AutoRetry(boolean on, int maxAttempts, int gapMinutes) {
        public static final AutoRetry OFF = new AutoRetry(false, 0, 0);
    }

    @Transactional(readOnly = true)
    public AutoRetry autoRetry(TenantId tenantId) {
        return settingsRepo.findByTenantId(tenantId).map(s -> {
            Integer m = s.getAutoRetryMaxAttempts(), g = s.getAutoRetryGapMinutes();
            return s.isAutoRetryPosting() && m != null && g != null && m > 0 && g > 0 ? new AutoRetry(true, m, g) : AutoRetry.OFF;
        }).orElse(AutoRetry.OFF);
    }

    /** Businesses that switched automatic retry on. */
    @Transactional(readOnly = true)
    public java.util.List<TenantId> tenantsAutoRetrying() {
        return settingsRepo.findTenantsAutoRetrying();
    }

    /** Read-only: false (VOUCHER tender allowed, as before) for a tenant with no settings row. */
    @Transactional(readOnly = true)
    public boolean restrictVoucherTender(TenantId tenantId) {
        return settingsRepo.findByTenantId(tenantId).map(PosSettings::isRestrictVoucherTender).orElse(false);
    }

    /** Read-only: false (no exchanges) for a tenant with no settings row. */
    @Transactional(readOnly = true)
    public boolean exchanges(TenantId tenantId) {
        return settingsRepo.findByTenantId(tenantId).map(PosSettings::isExchanges).orElse(false);
    }

    /** Read-only: false (no cash drops or paid-outs) for a tenant with no settings row. */
    @Transactional(readOnly = true)
    public boolean cashMovements(TenantId tenantId) {
        return settingsRepo.findByTenantId(tenantId).map(PosSettings::isCashMovements).orElse(false);
    }

    /** Read-only: false (no payment records) for a tenant with no settings row. */
    @Transactional(readOnly = true)
    public boolean recordPayments(TenantId tenantId) {
        return settingsRepo.findByTenantId(tenantId).map(PosSettings::isRecordPayments).orElse(false);
    }

    /** Read-only: false (one till, today's behaviour) for a tenant with no settings row. */
    @Transactional(readOnly = true)
    public boolean multiTill(TenantId tenantId) {
        return settingsRepo.findByTenantId(tenantId).map(PosSettings::isMultiTill).orElse(false);
    }

    /** Read-only: "POS" (the old behaviour) for a tenant with no settings row. */
    @Transactional(readOnly = true)
    public String stockSource(TenantId tenantId) {
        return settingsRepo.findByTenantId(tenantId).map(PosSettings::getStockSource).orElse("POS");
    }

    /** Read-only: false (refuse a sale that would take stock below zero) for a tenant with no settings row. */
    @Transactional(readOnly = true)
    public boolean allowNegativeStock(TenantId tenantId) {
        return settingsRepo.findByTenantId(tenantId).map(PosSettings::isAllowNegativeStock).orElse(false);
    }

    /** Read-only: false (receipts are built fresh each time, the old behaviour) for a tenant with no settings row. */
    @Transactional(readOnly = true)
    public boolean storeReceipts(TenantId tenantId) {
        return settingsRepo.findByTenantId(tenantId).map(PosSettings::isStoreReceipts).orElse(false);
    }

    /** Read-only: false (the old behaviour) for a tenant with no settings row. */
    @Transactional(readOnly = true)
    public boolean accurateCashUp(TenantId tenantId) {
        return settingsRepo.findByTenantId(tenantId).map(PosSettings::isAccurateCashUp).orElse(false);
    }

    /** Read-only: the codes the old code used, and no refund netting, for a tenant with no settings row. */
    @Transactional(readOnly = true)
    public LedgerConfig ledgerConfig(TenantId tenantId) {
        return settingsRepo.findByTenantId(tenantId)
                .map(s -> new LedgerConfig(s.getGlCashAccountCode(), s.getGlRevenueAccountCode(),
                        s.getGlVatAccountCode(), s.isNetRefundsInLedger()))
                .orElse(LedgerConfig.DEFAULT);
    }

    public record LedgerConfig(String cashCode, String revenueCode, String vatCode, boolean netRefunds) {
        public static final LedgerConfig DEFAULT = new LedgerConfig("1010", "4000", "2100", false);
    }

    public record PriceControl(boolean enforced, java.math.BigDecimal maxDiscountPct) {
        public static final PriceControl OFF = new PriceControl(false, java.math.BigDecimal.ZERO);
    }
}