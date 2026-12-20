package za.co.handyflow.platform.pos.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "pos_settings")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class PosSettings {

    @Id private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false, unique = true))
    private TenantId tenantId;

    @Column(name = "cash_variance_tolerance_amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal cashVarianceToleranceAmount;

    @Column(name = "cash_variance_tolerance_pct", nullable = false, precision = 5, scale = 4)
    private BigDecimal cashVarianceTolerancePct;

    @Column(name = "cash_variance_critical_amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal cashVarianceCriticalAmount;

    @Column(name = "cash_variance_critical_pct", nullable = false, precision = 5, scale = 4)
    private BigDecimal cashVarianceCriticalPct;

    /** Phase 1A-2. When true, only POS_MANAGE / POS_ADMIN may sell off the catalogue price or discount beyond the limit. Off by default. */
    @Column(name = "enforce_price_control", nullable = false)
    private boolean enforcePriceControl = false;

    /** Largest line or transaction discount (percent) a seller without override rights may give, when enforcement is on. */
    @Column(name = "max_discount_pct_without_override", nullable = false, precision = 5, scale = 2)
    private BigDecimal maxDiscountPctWithoutOverride = BigDecimal.ZERO;

    /**
     * Phase 1A-5. When true: card, EFT and non-cash split sales join the open cash session, and expected cash counts
     * the cash part of split sales, cash taken on sales later refunded, and cash refunds paid from the drawer.
     * Off by default because it changes cash-up variances and what the session-close journal posts.
     */
    @Column(name = "accurate_cash_up", nullable = false)
    private boolean accurateCashUp = false;

    /** Phase 1A-8. When true, a refund above the amount below needs POS_MANAGE or POS_ADMIN. Off by default. */
    @Column(name = "enforce_refund_limit", nullable = false)
    private boolean enforceRefundLimit = false;

    @Column(name = "max_refund_without_manager", nullable = false, precision = 15, scale = 2)
    private BigDecimal maxRefundWithoutManager = BigDecimal.ZERO;

    /** Phase 1A-10. Chart-of-accounts codes the session-close journal posts to. Defaults are the codes used before. */
    @Column(name = "gl_cash_account_code",    nullable = false, length = 20) private String glCashAccountCode    = "1010";
    @Column(name = "gl_revenue_account_code", nullable = false, length = 20) private String glRevenueAccountCode = "4000";
    @Column(name = "gl_vat_account_code",     nullable = false, length = 20) private String glVatAccountCode     = "2100";

    /** When true the session-close journal is net of refunds attached to the session. Off by default. */
    @Column(name = "net_refunds_in_ledger", nullable = false)
    private boolean netRefundsInLedger = false;

    /**
     * Phase 1B-1c. Where sales take stock from: POS (its own tables, the default) or SUPPLYCHAIN. Not changed by the settings
     * screen; only the cut-over (a later step) moves a tenant, after balances are copied and reconciled.
     */
    @Column(name = "stock_source", nullable = false, length = 12)
    private String stockSource = "POS";

    /** Applies once stock comes from Supply Chain: sell below zero instead of refusing. Off by default. */
    @Column(name = "allow_negative_stock", nullable = false)
    private boolean allowNegativeStock = false;

    /** Phase 1B. When true the first receipt for a transaction is stored and later requests are logged reprints. Off by default. */
    @Column(name = "store_receipts", nullable = false)
    private boolean storeReceipts = false;

    /** Phase 1B-2. Several tills trade at once, each with its own session. Off by default. Sales ignore it until 1B-2b. */
    @Column(name = "multi_till", nullable = false)
    private boolean multiTill = false;

    /** Phase 1B-3. When true a sale also writes one payment record per tender (from 1B-3b). Off by default. */
    @Column(name = "record_payments", nullable = false)
    private boolean recordPayments = false;

    /** Phase 2B. When true a cashier can record cash drops, paid-outs and paid-ins on an open session. Off by default. */
    @Column(name = "cash_movements", nullable = false)
    private boolean cashMovements = false;

    /** Phase 2D. When true a cashier can exchange items in one step. Off by default. */
    @Column(name = "exchanges", nullable = false)
    private boolean exchanges = false;

    /** G0. When true the VOUCHER tender is refused on a sale, except the voucher leg an exchange creates. Off by default. */
    @Column(name = "restrict_voucher_tender", nullable = false)
    private boolean restrictVoucherTender = false;

    /** P4. When true, failed or stuck shift journals are retried by a sweep. Needs both numbers below; off by default. */
    @Column(name = "auto_retry_posting", nullable = false)
    private boolean autoRetryPosting = false;

    /** P4. Total attempts allowed per shift (the first one counts). No default: the owner chooses. */
    @Column(name = "auto_retry_max_attempts")
    private Integer autoRetryMaxAttempts;

    /** P4. Base gap in minutes; the wait before attempt n+1 is this many minutes times n. No default. */
    @Column(name = "auto_retry_gap_minutes")
    private Integer autoRetryGapMinutes;

    /** P3. When true a shift's journal is dated the day the shift closed (South African time), not the day it was posted. Off by default. */
    @Column(name = "journal_on_shift_date", nullable = false)
    private boolean journalOnShiftDate = false;

    /** T1. When true the VAT rate on each line follows the company's VAT setting (registered or not, standard rate on the day). Off by default. */
    @Column(name = "use_company_vat", nullable = false)
    private boolean useCompanyVat = false;

    /** T2b. When true a price at the till is the VAT-inclusive shelf price and the tax is the part of it. Off by default. */
    @Column(name = "prices_include_vat", nullable = false)
    private boolean pricesIncludeVat = false;

    /** A1. When true a sale on account needs a chosen customer who is not blocked. Off by default. */
    @Column(name = "require_customer_for_account", nullable = false)
    private boolean requireCustomerForAccount = false;

    /** A3. When true a sale on account raises a DRAFT invoice in Invoicing after it is stored. Off by default. */
    @Column(name = "invoice_account_sales", nullable = false)
    private boolean invoiceAccountSales = false;

    /** POS-2. Null until an owner confirms the setup checklist; a new business cannot sell before then. Existing businesses were confirmed by V1436. */
    @Column(name = "setup_confirmed_at")
    private Instant setupConfirmedAt;

    @Column(name = "created_at") private Instant createdAt;
    @Column(name = "updated_at") private Instant updatedAt;

    // Defaults: R20 flat floor OR 1% of expected cash (whichever is
    // greater) absorbs till-counting noise without alerting; beyond R200
    // or 5% (whichever is greater) escalates to CRITICAL instead of
    // WARNING. See PosService.evaluateCashVariance() for how these four
    // numbers combine — tenant admin can retune all four via Settings.
    public static PosSettings defaults(TenantId tenantId) {
        PosSettings s = new PosSettings();
        s.tenantId = tenantId;
        s.cashVarianceToleranceAmount = new BigDecimal("20.00");
        s.cashVarianceTolerancePct    = new BigDecimal("0.0100");
        s.cashVarianceCriticalAmount  = new BigDecimal("200.00");
        s.cashVarianceCriticalPct     = new BigDecimal("0.0500");
        s.createdAt = Instant.now();
        s.updatedAt = Instant.now();
        s.applySafeProfile();   // POS-2: a new business starts with the protections on
        return s;
    }

    /** Largest refund / discount a cashier gets when the safe profile sets them (only where they are still zero). */
    public static final BigDecimal SAFE_MAX_REFUND = new BigDecimal("500.00");
    public static final BigDecimal SAFE_MAX_DISCOUNT_PCT = new BigDecimal("10.00");

    /**
     * POS-2 safe profile: price control, refund limit, accurate cash-up, payment records, refund netting, voucher
     * restriction, customer for account sales, invoices for account sales and company VAT all on.
     * Limits are only filled in where they are still zero, so an owner's own numbers survive.
     */
    public void applySafeProfile() {
        this.enforcePriceControl = true;
        this.accurateCashUp = true;
        this.netRefundsInLedger = true;
        this.enforceRefundLimit = true;
        this.recordPayments = true;
        this.restrictVoucherTender = true;
        this.requireCustomerForAccount = true;
        this.invoiceAccountSales = true;
        this.useCompanyVat = true;
        if (this.maxRefundWithoutManager == null || this.maxRefundWithoutManager.signum() == 0) this.maxRefundWithoutManager = SAFE_MAX_REFUND;
        if (this.maxDiscountPctWithoutOverride == null || this.maxDiscountPctWithoutOverride.signum() == 0) this.maxDiscountPctWithoutOverride = SAFE_MAX_DISCOUNT_PCT;
        this.updatedAt = Instant.now();
    }

    public boolean isSetupConfirmed() { return setupConfirmedAt != null; }

    public void confirmSetup() {
        if (this.setupConfirmedAt == null) this.setupConfirmedAt = Instant.now();
        this.updatedAt = Instant.now();
    }

    public void updateLedger(String cash, String revenue, String vat, Boolean netRefunds) {
        if (cash != null && !cash.isBlank())       this.glCashAccountCode    = cash.trim();
        if (revenue != null && !revenue.isBlank()) this.glRevenueAccountCode = revenue.trim();
        if (vat != null && !vat.isBlank())         this.glVatAccountCode     = vat.trim();
        if (netRefunds != null)                    this.netRefundsInLedger   = netRefunds;
        this.updatedAt = Instant.now();
    }

    public void updateRefundLimit(Boolean enforce, BigDecimal max) {
        if (enforce != null) this.enforceRefundLimit = enforce;
        if (max != null)     this.maxRefundWithoutManager = max;
        this.updatedAt = Instant.now();
    }

    /** Only the stock cut-over calls this. */
    public void changeStockSource(String source) {
        if (!"POS".equals(source) && !"SUPPLYCHAIN".equals(source)) throw new IllegalArgumentException("Unknown stock source: " + source);
        this.stockSource = source;
        this.updatedAt = Instant.now();
    }

    public void updateAllowNegativeStock(Boolean on) {
        if (on != null) { this.allowNegativeStock = on; this.updatedAt = Instant.now(); }
    }

    /** Only the till service calls this, after checking the rules. */
    public void changeMultiTill(boolean on) {
        this.multiTill = on;
        this.updatedAt = Instant.now();
    }

    public void updateRestrictVoucherTender(Boolean on) {
        if (on != null) { this.restrictVoucherTender = on; this.updatedAt = Instant.now(); }
    }

    /** Null means unchanged. A number that is not above zero is ignored. */
    public void updateAutoRetry(Boolean on, Integer maxAttempts, Integer gapMinutes) {
        if (on != null) this.autoRetryPosting = on;
        if (maxAttempts != null && maxAttempts > 0) this.autoRetryMaxAttempts = maxAttempts;
        if (gapMinutes != null && gapMinutes > 0) this.autoRetryGapMinutes = gapMinutes;
        if (on != null || maxAttempts != null || gapMinutes != null) this.updatedAt = Instant.now();
    }

    public void updateJournalOnShiftDate(Boolean on) {
        if (on != null) { this.journalOnShiftDate = on; this.updatedAt = Instant.now(); }
    }

    public void updateUseCompanyVat(Boolean on) {
        if (on != null) { this.useCompanyVat = on; this.updatedAt = Instant.now(); }
    }

    public void updatePricesIncludeVat(Boolean on) {
        if (on != null) { this.pricesIncludeVat = on; this.updatedAt = Instant.now(); }
    }

    public void updateRequireCustomerForAccount(Boolean on) {
        if (on != null) { this.requireCustomerForAccount = on; this.updatedAt = Instant.now(); }
    }

    public void updateInvoiceAccountSales(Boolean on) {
        if (on != null) { this.invoiceAccountSales = on; this.updatedAt = Instant.now(); }
    }

    public void updateExchanges(Boolean on) {
        if (on != null) { this.exchanges = on; this.updatedAt = Instant.now(); }
    }

    public void updateCashMovements(Boolean on) {
        if (on != null) { this.cashMovements = on; this.updatedAt = Instant.now(); }
    }

    public void updateRecordPayments(Boolean on) {
        if (on != null) { this.recordPayments = on; this.updatedAt = Instant.now(); }
    }

    public void updateStoreReceipts(Boolean on) {
        if (on != null) { this.storeReceipts = on; this.updatedAt = Instant.now(); }
    }

    public void updateAccurateCashUp(Boolean on) {
        if (on != null) { this.accurateCashUp = on; this.updatedAt = Instant.now(); }
    }

    public void updatePriceControl(Boolean enforce, BigDecimal maxDiscountPct) {
        if (enforce != null)        this.enforcePriceControl = enforce;
        if (maxDiscountPct != null) this.maxDiscountPctWithoutOverride = maxDiscountPct;
        this.updatedAt = Instant.now();
    }

    public void update(BigDecimal toleranceAmount, BigDecimal tolerancePct,
                       BigDecimal criticalAmount, BigDecimal criticalPct) {
        if (toleranceAmount != null) this.cashVarianceToleranceAmount = toleranceAmount;
        if (tolerancePct    != null) this.cashVarianceTolerancePct    = tolerancePct;
        if (criticalAmount  != null) this.cashVarianceCriticalAmount  = criticalAmount;
        if (criticalPct     != null) this.cashVarianceCriticalPct     = criticalPct;
        this.updatedAt = Instant.now();
    }
}