package za.co.handyflow.platform.pos.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.pos.application.internal.PosService;
import za.co.handyflow.platform.pos.application.internal.PosSettingsService;
import za.co.handyflow.platform.pos.dto.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/pos")
@RequiredArgsConstructor
@Tag(name = "POS & Stock", description = "Point of sale, inventory management and purchase orders")
public class PosController {

    private final PosService posService;
    private final PosSettingsService posSettingsService;
    private final za.co.handyflow.platform.pos.application.internal.PosDocumentService documents;
    private final za.co.handyflow.platform.pos.application.internal.PosDocumentMailService documentMail;
    private final za.co.handyflow.platform.pos.application.internal.PosDailySummaryService dailySummary;
    private final za.co.handyflow.platform.pos.application.internal.PosLedgerCodesService ledgerCodes;
    private final za.co.handyflow.platform.pos.application.internal.PosInsightService insight;
    private final za.co.handyflow.platform.pos.application.internal.PosAccountInvoicingService accountInvoicing;
    private final za.co.handyflow.platform.pos.application.internal.PosLoyaltyService loyalty;

    // ── Summary ───────────────────────────────────────────────────────────────

    @GetMapping("/summary")
    @PreAuthorize("hasAuthority('POS_READ')")
    @Operation(summary = "POS dashboard — sales today, this month, low stock alerts, pending POs")
    public ResponseEntity<ApiResponse<PosSummaryResponse>> getSummary() {
        return ResponseEntity.ok(ApiResponse.success(
                posService.getSummary(TenantContext.getTenantIdAsObject())));
    }

    // ── Cash Sessions ─────────────────────────────────────────────────────────

    @GetMapping("/cash-sessions/current")
    @PreAuthorize("hasAuthority('POS_SELL')")
    @Operation(summary = "Get the currently open cash session, if any")
    public ResponseEntity<ApiResponse<CashSessionResponse>> getCurrentSession(
            @RequestHeader(value = "X-Pos-Till", required = false) UUID tillId) {
        return ResponseEntity.ok(ApiResponse.success(
                posService.getOpenSession(TenantContext.getTenantIdAsObject(), tillId).orElse(null)));
    }

    @GetMapping("/cash-sessions")
    @PreAuthorize("hasAuthority('POS_READ')")
    @Operation(summary = "List all cash sessions — history of shifts")
    public ResponseEntity<ApiResponse<Page<CashSessionResponse>>> getSessions(Pageable pageable) {
        return ResponseEntity.ok(ApiResponse.success(
                posService.getSessions(TenantContext.getTenantIdAsObject(), pageable)));
    }

    @PostMapping("/cash-sessions/open")
    @PreAuthorize("hasAuthority('POS_SELL')")
    @Operation(summary = "Open a cash session — must be done before processing CASH sales")
    public ResponseEntity<ApiResponse<CashSessionResponse>> openSession(
            @Valid @RequestBody OpenCashSessionRequest req,
            @RequestHeader(value = "X-Pos-Till", required = false) UUID tillId) {
        String userName = TenantContext.getCurrentUserName();
        return ResponseEntity.status(201).body(ApiResponse.success("Cash session opened",
                posService.openCashSession(TenantContext.getTenantIdAsObject(),
                        TenantContext.getCurrentUserId(), userName, req, tillId)));
    }

    @PostMapping("/cash-sessions/{id}/close")
    @PreAuthorize("hasAuthority('POS_SELL')")
    @Operation(summary = "Close a cash session — triggers cash-up and variance calculation")
    public ResponseEntity<ApiResponse<CashSessionResponse>> closeSession(
            @PathVariable UUID id,
            @Valid @RequestBody CloseCashSessionRequest req) {
        String userName = TenantContext.getCurrentUserName();
        return ResponseEntity.ok(ApiResponse.success("Cash session closed",
                posService.closeCashSession(TenantContext.getTenantIdAsObject(), id,
                        TenantContext.getCurrentUserId(), userName, req, isManager())));
    }

    @PostMapping("/cash-sessions/{id}/movements")
    @PreAuthorize("hasAuthority('POS_SELL')")
    @Operation(summary = "Record a cash drop, paid-out or paid-in on an open session (only when switched on in POS settings)")
    public ResponseEntity<ApiResponse<CashMovementResponse>> recordCashMovement(
            @PathVariable UUID id, @RequestBody CreateCashMovementRequest req) {
        return ResponseEntity.status(201).body(ApiResponse.success("Cash movement recorded",
                posService.recordCashMovement(TenantContext.getTenantIdAsObject(), id,
                        TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName(), req)));
    }

    @GetMapping("/cash-sessions/{id}/movements")
    @PreAuthorize("hasAuthority('POS_READ')")
    @Operation(summary = "Cash drops, paid-outs and paid-ins recorded on a session, oldest first")
    public ResponseEntity<ApiResponse<java.util.List<CashMovementResponse>>> cashMovements(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(
                posService.getCashMovements(TenantContext.getTenantIdAsObject(), id)));
    }

    @GetMapping("/cash-sessions/{id}/reconciliation")
    @PreAuthorize("hasAuthority('POS_READ')")
    @Operation(summary = "A cash session laid out for checking: cash count, sales and refunds, tenders from payment records, ledger status and plain findings")
    public ResponseEntity<ApiResponse<ReconciliationResponse>> reconciliation(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(
                posService.reconciliation(TenantContext.getTenantIdAsObject(), id)));
    }

    @GetMapping("/reports/margin")
    @PreAuthorize("hasAuthority('POS_MANAGE')")
    @Operation(summary = "Margin per item for a date range, from the cost kept on each sale line (ex-VAT; revenue with no known cost is shown apart, never guessed)")
    public ResponseEntity<ApiResponse<MarginResponse>> margin(
            @RequestParam @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate from,
            @RequestParam @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate to) {
        return ResponseEntity.ok(ApiResponse.success(
                posService.margin(TenantContext.getTenantIdAsObject(), from, to)));
    }

    @GetMapping("/reports/sales-by")
    @PreAuthorize("hasAuthority('POS_READ')")
    @Operation(summary = "Sales less refunds per till or per cashier for a date range (groupBy TILL or CASHIER; at most 366 days; voids left out)")
    public ResponseEntity<ApiResponse<SalesByResponse>> salesBy(
            @RequestParam @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate from,
            @RequestParam @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate to,
            @RequestParam String groupBy) {
        return ResponseEntity.ok(ApiResponse.success(
                posService.salesBy(TenantContext.getTenantIdAsObject(), from, to, groupBy)));
    }

    @GetMapping("/reports/suspicious-activity")
    @PreAuthorize("hasAnyAuthority('POS_MANAGE','POS_ADMIN')")
    @Operation(summary = "Who stands out: refunds, voids, discounts, paid-outs and short shifts per cashier against the business (at most 366 days)")
    public ResponseEntity<ApiResponse<za.co.handyflow.platform.pos.application.internal.PosInsightService.Fraud>> suspicious(
            @RequestParam @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate from,
            @RequestParam @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate to) {
        return ResponseEntity.ok(ApiResponse.success(insight.fraud(TenantContext.getTenantIdAsObject(), from, to)));
    }

    @GetMapping("/exports/transactions.csv")
    @PreAuthorize("hasAnyAuthority('POS_MANAGE','POS_ADMIN')")
    @Operation(summary = "Every sale and refund in a date range as a CSV file (at most 366 days and 50 000 rows). Recorded in the audit trail")
    public ResponseEntity<byte[]> exportTransactions(
            @RequestParam @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate from,
            @RequestParam @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate to) {
        byte[] csv = insight.transactionsCsv(TenantContext.getTenantIdAsObject(), from, to, TenantContext.getCurrentUserId());
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=\"pos-transactions-" + from + "-to-" + to + ".csv\"")
                .header("Content-Type", "text/csv; charset=UTF-8")
                .body(csv);
    }

    @GetMapping("/reports/ledger-reconciliation")
    @PreAuthorize("hasAuthority('POS_MANAGE')")
    @Operation(summary = "Which POS takings reached the ledger, by shift and payment method, for a date range (read-only; at most 366 days). Step 1 of the historic catch-up; it posts nothing")
    public ResponseEntity<ApiResponse<LedgerReconResponse>> ledgerReconciliation(
            @RequestParam @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate from,
            @RequestParam @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate to) {
        return ResponseEntity.ok(ApiResponse.success(
                posService.ledgerReconciliation(TenantContext.getTenantIdAsObject(), from, to)));
    }

    @GetMapping("/reports/untyped-items")
    @PreAuthorize("hasAuthority('POS_MANAGE')")
    @Operation(summary = "Items POS sold in a date range whose catalogue entry has no item type, so POS counts them as stock (read-only; at most 366 days and 500 items)")
    public ResponseEntity<ApiResponse<UntypedItemsResponse>> untypedItems(
            @RequestParam @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate from,
            @RequestParam @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate to) {
        return ResponseEntity.ok(ApiResponse.success(
                posService.untypedItems(TenantContext.getTenantIdAsObject(), from, to)));
    }

    @GetMapping("/reports/tax-classes")
    @PreAuthorize("hasAuthority('POS_MANAGE')")
    @Operation(summary = "Takings split by tax class (standard, zero-rated, exempt, not recorded), sales less refunds, for a date range. Read-only; at most 366 days. Not a VAT return.")
    public ResponseEntity<ApiResponse<TaxClassesResponse>> taxClasses(
            @RequestParam @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate from,
            @RequestParam @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate to) {
        return ResponseEntity.ok(ApiResponse.success(
                posService.taxClasses(TenantContext.getTenantIdAsObject(), from, to)));
    }

    @GetMapping("/attention")
    @PreAuthorize("hasAuthority('POS_MANAGE')")
    @Operation(summary = "Closed cash sessions whose sales journal did not reach the ledger, newest first, so a manager can fix the cause and post again")
    public ResponseEntity<ApiResponse<java.util.List<CashSessionResponse>>> attention() {
        return ResponseEntity.ok(ApiResponse.success(
                posService.sessionsNeedingAttention(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/cash-sessions/{id}/repost-journal")
    @PreAuthorize("hasAuthority('POS_MANAGE')")
    @Operation(summary = "Post a closed session's sales journal to the ledger again (for example after a missing account was added). One journal per session, so repeating is safe.")
    public ResponseEntity<ApiResponse<CashSessionResponse>> repostJournal(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success("Journal posted",
                posService.repostSessionJournal(TenantContext.getTenantIdAsObject(), id)));
    }

    @GetMapping("/cash-sessions/{id}/z-report")
    @PreAuthorize("hasAuthority('POS_READ')")
    @Operation(summary = "Generate Z-report for a session — end-of-day sales summary")
    public ResponseEntity<ApiResponse<ZReportResponse>> getZReport(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(
                posService.getZReport(TenantContext.getTenantIdAsObject(), id)));
    }

    @GetMapping("/customers/{customerId}/purchases")
    @PreAuthorize("hasAnyAuthority('POS_MANAGE','POS_ADMIN','POS_REFUND')")
    @Operation(summary = "A linked customer's POS sales and refunds, newest first, with totals (voids left out; at most 50 per page). Managers, administrators and refund staff only; each first-page look is recorded")
    public ResponseEntity<ApiResponse<CustomerPurchasesResponse>> customerPurchases(
            @PathVariable UUID customerId,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return ResponseEntity.ok(ApiResponse.success(
                posService.customerPurchases(TenantContext.getTenantIdAsObject(), customerId, page, size)));
    }

    @GetMapping("/customers/search")
    @PreAuthorize("hasAuthority('POS_SELL')")
    @Operation(summary = "Find a CRM customer by the start of their name, email or phone, to link a sale to them (at most 10; nothing under two characters)")
    public ResponseEntity<ApiResponse<java.util.List<CustomerPick>>> searchCustomers(@RequestParam String q) {
        return ResponseEntity.ok(ApiResponse.success(
                posService.searchCustomers(TenantContext.getTenantIdAsObject(), q)));
    }

    // ── POS Terminal — Sales ──────────────────────────────────────────────────

    @PostMapping("/sell")
    @PreAuthorize("hasAuthority('POS_SELL')")
    @Operation(summary = "Process a sale — validates stock, deducts inventory, calculates change. " +
            "Supports single payment, split payment (CASH+CARD), and transaction-level discounts.")
    public ResponseEntity<ApiResponse<TransactionResponse>> processSale(
            @Valid @RequestBody ProcessSaleRequest req,
            @RequestHeader(value = "X-Pos-Till", required = false) UUID tillId) {
        String staffName = TenantContext.getCurrentUserName();
        // Supervisors (POS_MANAGE / POS_ADMIN) may override price and discount limits when a tenant turns price control on.
        var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        boolean canOverride = auth != null && auth.getAuthorities().stream()
                .anyMatch(a -> "POS_MANAGE".equals(a.getAuthority()) || "POS_ADMIN".equals(a.getAuthority()));
        var done = posService.processSale(TenantContext.getTenantIdAsObject(),
                TenantContext.getCurrentUserId(), staffName, req, canOverride, tillId);
        // A3: after the sale has committed. Does nothing unless the tenant turned it on, and never fails the sale.
        accountInvoicing.afterSale(TenantContext.getTenantIdAsObject(), done.id());
        // L2: points for a member, after the sale has committed. Never fails the sale; a sale missed here can be caught up by a manager.
        try {
            loyalty.earnForSale(TenantContext.getTenantIdAsObject(), done.id(), TenantContext.getCurrentUserId(), staffName);
        } catch (RuntimeException e) {
            org.slf4j.LoggerFactory.getLogger(PosController.class).warn("Loyalty points for sale {} did not complete: {}", done.id(), e.getMessage());
        }
        return ResponseEntity.status(201).body(ApiResponse.success("Sale completed", done));
    }

    @GetMapping("/account-invoices")
    @PreAuthorize("hasAuthority('POS_MANAGE')")
    @Operation(summary = "Sales on account with no finished invoice (newest first, at most 200), with where each one stands. Read-only.")
    public ResponseEntity<ApiResponse<java.util.List<AccountInvoiceRow>>> accountInvoices() {
        return ResponseEntity.ok(ApiResponse.success(accountInvoicing.needingInvoice(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/transactions/{id}/invoice")
    @PreAuthorize("hasAuthority('POS_MANAGE')")
    @Operation(summary = "Where the invoice for one sale on account stands (number, status, paid, credited, owing), read from Invoicing now. Read-only; POS stores no balance.")
    public ResponseEntity<ApiResponse<AccountInvoiceStatus>> accountInvoiceStatus(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(accountInvoicing.status(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/transactions/{id}/invoice")
    @PreAuthorize("hasAuthority('POS_MANAGE')")
    @Operation(summary = "Make (or retry) the DRAFT invoice for a sale on account. Never issues it, and never changes the sale. An invoice already made is never made again.")
    public ResponseEntity<ApiResponse<AccountInvoiceRow>> invoiceAccountSale(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success("Draft invoice made", accountInvoicing.invoice(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/price-cart")
    @PreAuthorize("hasAuthority('POS_SELL')")
    @Operation(summary = "Price a cart the way a sale would (line discounts, sale discount, VAT per line). Read-only: saves nothing and does not touch stock.")
    public ResponseEntity<ApiResponse<PriceCartResponse>> priceCart(@Valid @RequestBody PriceCartRequest req) {
        return ResponseEntity.ok(ApiResponse.success(posService.priceCart(TenantContext.getTenantIdAsObject(), req)));
    }

    @GetMapping("/transactions")
    @PreAuthorize("hasAuthority('POS_READ')")
    @Operation(summary = "List sales transactions — excludes VOIDED by default")
    public ResponseEntity<ApiResponse<Page<TransactionResponse>>> getTransactions(Pageable pageable) {
        return ResponseEntity.ok(ApiResponse.success(
                posService.getTransactions(TenantContext.getTenantIdAsObject(), pageable)));
    }

    @GetMapping("/transactions/{id}")
    @PreAuthorize("hasAuthority('POS_READ')")
    @Operation(summary = "Get full transaction detail including all line items")
    public ResponseEntity<ApiResponse<TransactionResponse>> getTransaction(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(
                posService.getTransaction(TenantContext.getTenantIdAsObject(), id)));
    }

    private static ResponseEntity<byte[]> pdf(byte[] body, String name) {
        return ResponseEntity.ok().contentType(org.springframework.http.MediaType.APPLICATION_PDF)
                .header(org.springframework.http.HttpHeaders.CONTENT_DISPOSITION,
                        org.springframework.http.ContentDisposition.attachment().filename(name).build().toString())
                .header("X-Content-Type-Options", "nosniff").body(body);
    }

    @GetMapping("/transactions/{id}/pdf")
    @PreAuthorize("hasAuthority('POS_READ')")
    @Operation(summary = "PDF of a sale (till slip, receipt or tax invoice) or a refund (credit note). format = A4 or SLIP. Buyer details are optional and not stored")
    public ResponseEntity<byte[]> transactionPdf(@PathVariable UUID id,
                                                 @RequestParam(defaultValue = "A4") String format,
                                                 @RequestParam(required = false) String buyerName,
                                                 @RequestParam(required = false) String buyerAddress,
                                                 @RequestParam(required = false) String buyerVat) {
        return pdf(documents.transaction(TenantContext.getTenantIdAsObject(), id, format, buyerName, buyerAddress, buyerVat), "pos-document.pdf");
    }

    @PostMapping("/transactions/{id}/pdf/email")
    @PreAuthorize("hasAnyAuthority('POS_SELL','POS_MANAGE','POS_ADMIN')")
    @Operation(summary = "Email the PDF of a sale or credit note to one address. At most 30 a person an hour")
    public ResponseEntity<ApiResponse<Void>> emailTransactionPdf(@PathVariable UUID id,
            @RequestBody za.co.handyflow.platform.pos.application.internal.PosDocumentMailService.MailRequest req) {
        documentMail.sendTransaction(TenantContext.getTenantIdAsObject(), id, req);
        return ResponseEntity.ok(ApiResponse.success("Sent", null));
    }

    @PostMapping("/cash-sessions/{id}/z-report/pdf/email")
    @PreAuthorize("hasAnyAuthority('POS_MANAGE','POS_ADMIN')")
    @Operation(summary = "Email a shift's Z-report PDF to one address")
    public ResponseEntity<ApiResponse<Void>> emailZReport(@PathVariable UUID id,
            @RequestBody za.co.handyflow.platform.pos.application.internal.PosDocumentMailService.MailRequest req) {
        documentMail.sendZReport(TenantContext.getTenantIdAsObject(), id, req);
        return ResponseEntity.ok(ApiResponse.success("Sent", null));
    }

    @GetMapping("/settings/daily-summary")
    @PreAuthorize("hasAnyAuthority('POS_MANAGE','POS_ADMIN')")
    @Operation(summary = "The nightly takings email: on or off, and where it goes")
    public ResponseEntity<ApiResponse<za.co.handyflow.platform.pos.application.internal.PosDailySummaryService.Settings>> dailySummarySettings() {
        return ResponseEntity.ok(ApiResponse.success(dailySummary.get(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping("/settings/daily-summary")
    @PreAuthorize("hasAuthority('POS_ADMIN')")
    @Operation(summary = "Turn the nightly takings email on or off and set the address. Recorded in the settings history")
    public ResponseEntity<ApiResponse<za.co.handyflow.platform.pos.application.internal.PosDailySummaryService.Settings>> updateDailySummary(
            @RequestBody za.co.handyflow.platform.pos.application.internal.PosDailySummaryService.Settings req) {
        return ResponseEntity.ok(ApiResponse.success(dailySummary.update(TenantContext.getTenantIdAsObject(), req)));
    }

    @GetMapping("/settings/ledger-codes")
    @PreAuthorize("hasAnyAuthority('POS_MANAGE','POS_ADMIN')")
    @Operation(summary = "Optional ledger accounts for card and EFT takings, paid-outs and cash drops. Blank = not used")
    public ResponseEntity<ApiResponse<za.co.handyflow.platform.pos.application.internal.PosLedgerCodesService.Codes>> ledgerCodes() {
        return ResponseEntity.ok(ApiResponse.success(ledgerCodes.get(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping("/settings/ledger-codes")
    @PreAuthorize("hasAuthority('POS_ADMIN')")
    @Operation(summary = "Set the optional ledger account codes. Recorded in the settings history")
    public ResponseEntity<ApiResponse<za.co.handyflow.platform.pos.application.internal.PosLedgerCodesService.Codes>> updateLedgerCodes(
            @RequestBody za.co.handyflow.platform.pos.application.internal.PosLedgerCodesService.Codes req) {
        return ResponseEntity.ok(ApiResponse.success(ledgerCodes.update(TenantContext.getTenantIdAsObject(), req)));
    }

    @GetMapping("/cash-sessions/{id}/z-report/pdf")
    @PreAuthorize("hasAnyAuthority('POS_MANAGE','POS_ADMIN')")
    @Operation(summary = "PDF of a shift's Z-report. format = A4 or SLIP")
    public ResponseEntity<byte[]> zReportPdf(@PathVariable UUID id, @RequestParam(defaultValue = "A4") String format) {
        return pdf(documents.zReport(TenantContext.getTenantIdAsObject(), id, format), "z-report.pdf");
    }

    @GetMapping("/transactions/{id}/receipt")
    @PreAuthorize("hasAuthority('POS_READ')")
    @Operation(summary = "Get structured receipt data including pre-rendered HTML — for printing or emailing")
    public ResponseEntity<ApiResponse<ReceiptResponse>> getReceipt(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(
                posService.getReceipt(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId())));
    }

    @GetMapping("/transactions/{id}/payments")
    @PreAuthorize("hasAuthority('POS_READ')")
    @Operation(summary = "Payment records of a sale or refund (empty for sales made before records were kept)")
    public ResponseEntity<ApiResponse<java.util.List<PaymentResponse>>> getPayments(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(
                posService.getPayments(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/transactions/{id}/void")
    @PreAuthorize("hasAnyAuthority('POS_ADMIN','POS_VOID')")
    @Operation(summary = "Void a transaction — reverses all stock movements. Requires POS_ADMIN or POS_VOID.")
    public ResponseEntity<ApiResponse<TransactionResponse>> voidTransaction(
            @PathVariable UUID id,
            @Valid @RequestBody VoidTransactionRequest req) {
        TransactionResponse voided = posService.voidTransaction(TenantContext.getTenantIdAsObject(), id, req, TenantContext.getCurrentUserId());
        takeBackPoints(id, true);
        return ResponseEntity.ok(ApiResponse.success("Transaction voided", voided));
    }

    /** L4: loyalty points follow the money. Runs after the refund or void has committed and never fails it; a manager can catch up what it missed. */
    private void takeBackPoints(UUID id, boolean isVoid) {
        try {
            if (isVoid) loyalty.reverseForVoid(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName());
            else loyalty.reverseForRefund(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName());
        } catch (RuntimeException e) {
            org.slf4j.LoggerFactory.getLogger(PosController.class).warn("Loyalty points for {} {} did not complete: {}", isVoid ? "void of sale" : "refund", id, e.getMessage());
        }
    }

    @PostMapping("/transactions/{id}/refund")
    @PreAuthorize("hasAnyAuthority('POS_MANAGE', 'POS_REFUND')")
    @Operation(summary = "Process a partial or full refund against a completed transaction. " +
            "Restores stock and creates a linked REFUND transaction record.")
    public ResponseEntity<ApiResponse<TransactionResponse>> refundTransaction(
            @PathVariable UUID id,
            @Valid @RequestBody ProcessRefundRequest req,
            @RequestHeader(value = "X-Pos-Till", required = false) UUID tillId) {
        String staffName = TenantContext.getCurrentUserName();
        // POS_REFUND alone can refund up to the tenant's refund limit (when set); POS_MANAGE / POS_ADMIN have no limit.
        var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        boolean manager = auth != null && auth.getAuthorities().stream()
                .anyMatch(a -> "POS_MANAGE".equals(a.getAuthority()) || "POS_ADMIN".equals(a.getAuthority()));
        TransactionResponse refund = posService.processRefund(TenantContext.getTenantIdAsObject(), id,
                TenantContext.getCurrentUserId(), staffName, req, manager, tillId);
        takeBackPoints(refund.id(), false);
        return ResponseEntity.status(201).body(ApiResponse.success("Refund processed", refund));
    }

    @PostMapping("/transactions/{id}/exchange")
    @PreAuthorize("hasAuthority('POS_SELL') and hasAnyAuthority('POS_MANAGE', 'POS_REFUND')")
    @Operation(summary = "Exchange items from a completed sale for new ones in one step (needs the Exchanges setting). " +
            "The customer pays any difference; a cheaper exchange is refused for now.")
    public ResponseEntity<ApiResponse<ExchangeResponse>> exchange(
            @PathVariable UUID id,
            @Valid @RequestBody ExchangeRequest req,
            @RequestHeader(value = "X-Pos-Till", required = false) UUID tillId) {
        String staffName = TenantContext.getCurrentUserName();
        var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        boolean manager = auth != null && auth.getAuthorities().stream()
                .anyMatch(a -> "POS_MANAGE".equals(a.getAuthority()) || "POS_ADMIN".equals(a.getAuthority()));
        ExchangeResponse done = posService.processExchange(TenantContext.getTenantIdAsObject(), id,
                TenantContext.getCurrentUserId(), staffName, req, manager, tillId);
        if (done.refund() != null) takeBackPoints(done.refund().id(), false);
        return ResponseEntity.status(201).body(ApiResponse.success("Exchange processed", done));
    }

    // ── Barcode lookup ────────────────────────────────────────────────────────

    @GetMapping("/barcode/{barcode}")
    @PreAuthorize("hasAuthority('POS_SELL')")
    @Operation(summary = "Look up a stock item by barcode — for POS terminal scanning")
    public ResponseEntity<ApiResponse<StockItemResponse>> lookupBarcode(
            @PathVariable String barcode) {
        return ResponseEntity.ok(ApiResponse.success(
                posService.lookupByBarcode(TenantContext.getTenantIdAsObject(), barcode)));
    }

    // ── Stock Items ───────────────────────────────────────────────────────────

    @GetMapping("/stock")
    @PreAuthorize("hasAuthority('POS_READ')")
    @Operation(summary = "List all stock items with current quantities, selling prices and low-stock flags")
    public ResponseEntity<ApiResponse<Page<StockItemResponse>>> getStockItems(Pageable pageable) {
        return ResponseEntity.ok(ApiResponse.success(
                posService.getStockItems(TenantContext.getTenantIdAsObject(), pageable)));
    }

    @GetMapping("/stock/low")
    @PreAuthorize("hasAuthority('POS_READ')")
    @Operation(summary = "Items below reorder level — use this to drive purchase order creation")
    public ResponseEntity<ApiResponse<List<StockItemResponse>>> getLowStock() {
        return ResponseEntity.ok(ApiResponse.success(
                posService.getLowStockItems(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/stock")
    @PreAuthorize("hasAuthority('POS_MANAGE')")
    @Operation(summary = "Add a catalogue item to stock tracking — creates opening stock movement if qty > 0")
    public ResponseEntity<ApiResponse<StockItemResponse>> createStockItem(
            @Valid @RequestBody CreateStockItemRequest req) {
        return ResponseEntity.status(201).body(ApiResponse.success("Stock item created",
                posService.createStockItem(TenantContext.getTenantIdAsObject(), req)));
    }

    @PutMapping("/stock/{id}")
    @PreAuthorize("hasAuthority('POS_MANAGE')")
    @Operation(summary = "Update reorder level, cost price or bin location for a stock item")
    public ResponseEntity<ApiResponse<StockItemResponse>> updateStockItem(
            @PathVariable UUID id,
            @RequestBody UpdateStockItemRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Stock item updated",
                posService.updateStockItem(TenantContext.getTenantIdAsObject(), id, req)));
    }

    @GetMapping("/stock/{id}/movements")
    @PreAuthorize("hasAuthority('POS_READ')")
    @Operation(summary = "Full audit trail of every stock in/out for an item — SALE, PURCHASE, ADJUSTMENT, RETURN, WASTE")
    public ResponseEntity<ApiResponse<List<StockMovementResponse>>> getMovements(
            @PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(
                posService.getStockMovements(TenantContext.getTenantIdAsObject(), id)));
    }

    // ── Stock Adjustments ─────────────────────────────────────────────────────

    @GetMapping("/adjustments")
    @PreAuthorize("hasAuthority('POS_READ')")
    @Operation(summary = "List stock adjustments — stocktakes, damage write-offs, theft")
    public ResponseEntity<ApiResponse<Page<StockAdjustmentResponse>>> getAdjustments(Pageable pageable) {
        return ResponseEntity.ok(ApiResponse.success(
                posService.getAdjustments(TenantContext.getTenantIdAsObject(), pageable)));
    }

    @PostMapping("/adjustments")
    @PreAuthorize("hasAuthority('POS_MANAGE')")
    @Operation(summary = "Create a stock adjustment in DRAFT — add lines, review, then apply")
    public ResponseEntity<ApiResponse<StockAdjustmentResponse>> createAdjustment(
            @Valid @RequestBody CreateStockAdjustmentRequest req) {
        return ResponseEntity.status(201).body(ApiResponse.success("Adjustment created",
                posService.createAdjustment(TenantContext.getTenantIdAsObject(), req,
                        TenantContext.getCurrentUserId())));
    }

    @PostMapping("/adjustments/{id}/apply")
    @PreAuthorize("hasAuthority('POS_MANAGE')")
    @Operation(summary = "Apply a DRAFT adjustment — permanently updates stock levels and creates movement records")
    public ResponseEntity<ApiResponse<StockAdjustmentResponse>> applyAdjustment(
            @PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success("Adjustment applied",
                posService.applyAdjustment(TenantContext.getTenantIdAsObject(), id,
                        TenantContext.getCurrentUserId())));
    }

    // ── Purchase Orders ───────────────────────────────────────────────────────

    @GetMapping("/purchase-orders")
    @PreAuthorize("hasAuthority('POS_READ')")
    @Operation(summary = "List purchase orders — filter by status using ?status=ORDERED")
    public ResponseEntity<ApiResponse<Page<PurchaseOrderResponse>>> getPurchaseOrders(Pageable pageable) {
        return ResponseEntity.ok(ApiResponse.success(
                posService.getPurchaseOrders(TenantContext.getTenantIdAsObject(), pageable)));
    }

    @PostMapping("/purchase-orders")
    @PreAuthorize("hasAuthority('POS_MANAGE')")
    @Operation(summary = "Create a purchase order — automatically sets status to ORDERED")
    public ResponseEntity<ApiResponse<PurchaseOrderResponse>> createPurchaseOrder(
            @Valid @RequestBody CreatePurchaseOrderRequest req) {
        return ResponseEntity.status(201).body(ApiResponse.success("Purchase order created",
                posService.createPurchaseOrder(TenantContext.getTenantIdAsObject(),
                        TenantContext.getCurrentUserId(), req)));
    }

    @PostMapping("/purchase-orders/{id}/receive")
    @PreAuthorize("hasAuthority('POS_MANAGE')")
    @Operation(summary = "Record delivery against a PO — adds to stock, updates cost price, marks RECEIVED or PARTIALLY_RECEIVED")
    public ResponseEntity<ApiResponse<PurchaseOrderResponse>> receiveStock(
            @PathVariable UUID id,
            @RequestBody ReceiveStockRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Stock received",
                posService.receiveStock(TenantContext.getTenantIdAsObject(), id, req,
                        TenantContext.getCurrentUserId())));
    }

    // ── Settings ──────────────────────────────────────────────────────────────

    @GetMapping("/settings")
    @PreAuthorize("hasAuthority('POS_READ')")
    @Operation(summary = "Get POS settings — cash-up variance alert thresholds")
    public ResponseEntity<ApiResponse<PosSettingsResponse>> getSettings() {
        return ResponseEntity.ok(ApiResponse.success(
                posSettingsService.getSettings(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping("/settings")
    @PreAuthorize("hasAuthority('POS_ADMIN')")
    @Operation(summary = "Update POS settings. POS administrators only: these settings switch the shop's controls on and off. Every change is recorded in the history")
    public ResponseEntity<ApiResponse<PosSettingsResponse>> updateSettings(
            @Valid @RequestBody UpdatePosSettingsRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Settings updated",
                posSettingsService.updateSettings(TenantContext.getTenantIdAsObject(), req)));
    }

    @GetMapping("/settings/checklist")
    @PreAuthorize("hasAuthority('POS_READ')")
    @Operation(summary = "The setup checklist a new business confirms before its first sale")
    public ResponseEntity<ApiResponse<za.co.handyflow.platform.pos.dto.PosSetupDtos.Checklist>> setupChecklist() {
        return ResponseEntity.ok(ApiResponse.success(posSettingsService.checklist(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/settings/confirm-setup")
    @PreAuthorize("hasAuthority('POS_ADMIN')")
    @Operation(summary = "Confirm the setup checklist so the first sale can be made. Refused while a blocking item is wrong")
    public ResponseEntity<ApiResponse<za.co.handyflow.platform.pos.dto.PosSetupDtos.Checklist>> confirmSetup() {
        return ResponseEntity.ok(ApiResponse.success("Setup confirmed",
                posSettingsService.confirmSetup(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/settings/safe-profile")
    @PreAuthorize("hasAuthority('POS_ADMIN')")
    @Operation(summary = "Switch on the recommended controls for a business that already trades. Limits already set are kept")
    public ResponseEntity<ApiResponse<PosSettingsResponse>> applySafeProfile() {
        return ResponseEntity.ok(ApiResponse.success("Safe settings applied",
                posSettingsService.applySafeProfile(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/settings/history")
    @PreAuthorize("hasAnyAuthority('POS_MANAGE','POS_ADMIN')")
    @Operation(summary = "Who changed which POS setting, newest first")
    public ResponseEntity<ApiResponse<java.util.List<za.co.handyflow.platform.pos.dto.PosSetupDtos.SettingChange>>> settingsHistory(
            @RequestParam(defaultValue = "100") int limit) {
        return ResponseEntity.ok(ApiResponse.success(posSettingsService.history(TenantContext.getTenantIdAsObject(), limit)));
    }

    /** True for supervisors (POS_MANAGE or POS_ADMIN). */
    private static boolean isManager() {
        var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getAuthorities().stream().anyMatch(a -> "POS_MANAGE".equals(a.getAuthority()) || "POS_ADMIN".equals(a.getAuthority()));
    }
}
