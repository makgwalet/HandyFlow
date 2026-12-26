package za.co.handyflow.platform.admin.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.admin.domain.model.AdminAuditLog;
import za.co.handyflow.platform.admin.domain.repository.AdminAuditLogRepository;
import za.co.handyflow.platform.shared.EntitlementChanges;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.VatRateProvider;

import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.shared.document.DocumentRenderer;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;

/**
 * Phase 4 — Admin invoicing to tenants.
 *
 * Responsibilities:
 *  - Generate a structured tax invoice for any tenant for any billing period.
 *  - Render a professional PDF from an HTML template (DocumentRenderer).
 *  - Send the invoice by email via EmailService.
 *  - Persist every invoice to admin_tenant_invoices for history and resend.
 *  - Mark invoices as PAID (resolves PAST_DUE subscription status).
 *  - Auto-generate invoices for all ACTIVE tenants on the 1st of each month.
 *
 * WHY JDBC for reads? admin_tenant_invoices is an admin-only table not
 * mapped to any tenant-scoped JPA repository. JDBC avoids tenant context leakage.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdminInvoiceService {

    private final JdbcTemplate              jdbc;
    private final EmailService              emailService;
    private final AdminAuditLogRepository   auditRepo;
    private final AdminNotificationService  notificationService;
    // FIX (VAT consolidation pass): replaces the private static final
    // BigDecimal("0.15") literal that used to live here — see
    // VatRateProvider's own Javadoc for the full "scattered in 4+
    // places" finding this closes. rateFraction() (0.15) is what this
    // class's existing arithmetic already expects; ratePercent() (15.00)
    // is what PosService/CatalogueService use instead — same underlying
    // value, two representations, no call site had to change shape.
    private final VatRateProvider           vatRateProvider;
    private final DocumentRenderer          renderer;
    // Tier subscriptions (generic price book). Optional so older wiring and tests keep working; when absent every
    // module bills at the flat catalogue price as before.
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private ModuleTierService               moduleTierService;

    private static final NumberFormat ZAR;

    static {
        ZAR = NumberFormat.getInstance(new Locale("en", "ZA"));
        ZAR.setMinimumFractionDigits(2);
        ZAR.setMaximumFractionDigits(2);
    }

    // ── Generate invoice ──────────────────────────────────────────────────────

    /**
     * Generate a DRAFT invoice for a tenant for the given period.
     * Does NOT send email — call sendInvoice() after review.
     */
    @Transactional
    public Map<String, Object> generateInvoice(String tenantSlug, int year, int month,
                                               UUID adminId, String adminEmail) {
        // Resolve tenant
        Map<String, Object> tenant = resolveTenant(tenantSlug);
        UUID   tenantId    = (UUID)   tenant.get("id");
        String tenantName  = (String) tenant.get("name");
        String tenantEmail = (String) tenant.get("email");

        // One live invoice per company and month (H5). The unique index in V1520 is the guarantee; this gives a readable answer first.
        List<String> already = jdbc.queryForList("""
            SELECT invoice_number FROM admin_tenant_invoices
            WHERE tenant_id = ? AND period_year = ? AND period_month = ? AND status <> 'VOID'
            """, String.class, tenantId, year, month);
        if (!already.isEmpty()) throw invoiceExists(already.get(0));

        // Collect active/trial modules for this tenant
        List<Map<String, Object>> modules = jdbc.queryForList("""
            SELECT tm.module_key, tm.status, tm.trial_ends_at,
                   mc.name, mc.monthly_price
            FROM tenant_modules tm
            JOIN module_catalogue mc ON mc.key = tm.module_key
            WHERE tm.tenant_id = ?
              AND tm.status IN ('ACTIVE', 'TRIAL')
            ORDER BY mc.sort_order
            """, tenantId);

        if (modules.isEmpty()) throw new HandyFlowException(
                "No active modules for tenant: " + tenantSlug,
                HttpStatus.BAD_REQUEST, "NO_MODULES");

        // A priced tier subscription REPLACES the flat module charge (never added to it). Unpriced modules keep the
        // flat catalogue price. Prorated upgrade adjustments appear as their own lines.
        List<UUID> prorationsBilled = new ArrayList<>();
        if (moduleTierService != null) {
            Map<String, ModuleTierService.Charge> tier = moduleTierService.chargesFor(tenantId, YearMonth.of(year, month));
            List<Map<String, Object>> adjusted = new ArrayList<>();
            for (Map<String, Object> m : modules) {
                ModuleTierService.Charge c = tier.get((String) m.get("module_key"));
                boolean active = "ACTIVE".equals(m.get("status"));
                if (c == null || !active) { adjusted.add(m); continue; }
                Map<String, Object> line = new LinkedHashMap<>(m);
                line.put("name", m.get("name") + " – " + c.tierName() + (c.period() == TierPricing.Period.ANNUAL
                        ? (c.prepaid() ? " (annual, prepaid)" : " (annual)") : ""));
                line.put("monthly_price", c.amount());
                adjusted.add(line);
                if (c.proration() != null) {
                    Map<String, Object> adj = new LinkedHashMap<>(m);
                    adj.put("module_key", m.get("module_key") + ":upgrade-adjustment");
                    adj.put("name", m.get("name") + " – prorated upgrade to " + c.tierName());
                    adj.put("monthly_price", c.proration());
                    adjusted.add(adj);
                    prorationsBilled.add(c.prorationSubscriptionId());
                }
            }
            modules = adjusted;
        }

        // Calculate amounts — TRIAL modules billed at R0 (still listed for transparency)
        BigDecimal subtotal = modules.stream()
                .filter(m -> "ACTIVE".equals(m.get("status")))
                .map(m -> (BigDecimal) m.get("monthly_price"))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal vat   = subtotal.multiply(vatRateProvider.rateFraction()).setScale(2, RoundingMode.HALF_UP);
        BigDecimal total = subtotal.add(vat);

        // Invoice number: HF-INV-2026-0001
        String invoiceNumber = nextInvoiceNumber();
        String periodLabel   = YearMonth.of(year, month)
                .format(DateTimeFormatter.ofPattern("MMMM yyyy"));
        LocalDate dueDate    = LocalDate.of(year, month, 1).plusDays(30);

        // Build line items JSON
        StringBuilder lineItems = new StringBuilder("[");
        for (int i = 0; i < modules.size(); i++) {
            Map<String, Object> m = modules.get(i);
            boolean isActive = "ACTIVE".equals(m.get("status"));
            BigDecimal price = isActive ? (BigDecimal) m.get("monthly_price") : BigDecimal.ZERO;
            lineItems.append(String.format(
                    "{\"moduleKey\":\"%s\",\"name\":\"%s\",\"status\":\"%s\",\"price\":%.2f}",
                    m.get("module_key"), m.get("name"), m.get("status"), price));
            if (i < modules.size() - 1) lineItems.append(",");
        }
        lineItems.append("]");

        // Generate PDF
        byte[] pdf = generatePdf(invoiceNumber, tenantName, tenantEmail,
                periodLabel, dueDate, modules, subtotal, vat, total);
        String pdfBase64 = Base64.getEncoder().encodeToString(pdf);

        // Persist
        UUID invoiceId = UUID.randomUUID();
        try {
            jdbc.update("""
            INSERT INTO admin_tenant_invoices
            (id, invoice_number, tenant_id, tenant_name, tenant_email,
             period_year, period_month, period_label,
             subtotal, vat_amount, total, vat_rate,
             line_items, status, due_date, pdf_base64,
             generated_by, generated_by_email, created_at, updated_at)
            VALUES (?,?,?,?,?, ?,?,?, ?,?,?,?, ?::jsonb,'DRAFT',?,?, ?,?,NOW(),NOW())
            """,
                invoiceId, invoiceNumber, tenantId, tenantName, tenantEmail,
                year, month, periodLabel,
                subtotal, vat, total, vatRateProvider.rateFraction(),
                lineItems.toString(), dueDate, pdfBase64,
                adminId, adminEmail);
        } catch (DuplicateKeyException e) {   // two people, or two servers, at the same moment
            throw invoiceExists(null);
        }

        if (moduleTierService != null && !prorationsBilled.isEmpty()) moduleTierService.markProrationInvoiced(prorationsBilled);

        audit(adminId, adminEmail, "GENERATE_INVOICE", "INVOICE",
                invoiceId.toString(), invoiceNumber,
                "{\"tenant\":\"" + tenantSlug + "\",\"period\":\"" + periodLabel + "\",\"total\":" + total + "}");

        log.info("Generated invoice {} for {} period={} total=R{}", invoiceNumber, tenantSlug, periodLabel, total);
        return getInvoice(invoiceId);
    }

    /**
     * Send a DRAFT invoice by email. Moves status to SENT.
     */
    @Transactional
    public void sendInvoice(UUID invoiceId, UUID adminId, String adminEmail) {
        Map<String, Object> inv = jdbc.queryForMap(
                "SELECT * FROM admin_tenant_invoices WHERE id = ?", invoiceId);

        String status = (String) inv.get("status");
        if ("VOID".equals(status)) throw new HandyFlowException(
                "Cannot send a voided invoice", HttpStatus.BAD_REQUEST, "INVOICE_VOIDED");

        String email        = (String) inv.get("tenant_email");
        String tenantName   = (String) inv.get("tenant_name");
        String invoiceNum   = (String) inv.get("invoice_number");
        String periodLabel  = (String) inv.get("period_label");
        BigDecimal total    = (BigDecimal) inv.get("total");

        // Send email (PDF is large — link to portal rather than attach for now)
        String html = za.co.handyflow.platform.shared.EmailTemplates.subscriptionInvoiceEmail(
                tenantName, invoiceNum, periodLabel, "R " + ZAR.format(total));
        emailService.send(email,
                "HandyFlow Invoice " + invoiceNum + " — " + periodLabel, html);

        // Update status
        jdbc.update("""
            UPDATE admin_tenant_invoices
            SET status = 'SENT', sent_at = NOW(), updated_at = NOW()
            WHERE id = ?
            """, invoiceId);

        audit(adminId, adminEmail, "SEND_INVOICE", "INVOICE",
                invoiceId.toString(), invoiceNum,
                "{\"sentTo\":\"" + email + "\"}");

        log.info("Sent invoice {} to {} for period {}", invoiceNum, email, periodLabel);
    }

    /**
     * Mark invoice as PAID. If subscription was PAST_DUE, restores it to ACTIVE.
     */
    @Transactional
    public void markPaid(UUID invoiceId, UUID adminId, String adminEmail) {
        Map<String, Object> inv = jdbc.queryForMap(
                "SELECT * FROM admin_tenant_invoices WHERE id = ?", invoiceId);

        String invoiceNum = (String) inv.get("invoice_number");
        UUID   tenantId   = (UUID)   inv.get("tenant_id");

        // Fetch tenant name + total for the notification (best-effort)
        String tenantName = fetchTenantName(tenantId);
        String tenantSlug = fetchTenantSlug(tenantId);
        Object totalRaw   = inv.get("total");
        String amountStr  = totalRaw != null
            ? "R " + new java.math.BigDecimal(totalRaw.toString())
                  .setScale(2, java.math.RoundingMode.HALF_UP).toPlainString()
            : "unknown";

        jdbc.update("""
            UPDATE admin_tenant_invoices
            SET status = 'PAID', paid_at = NOW(), updated_at = NOW()
            WHERE id = ?
            """, invoiceId);

        // Restore subscription if it was PAST_DUE
        int restored = jdbc.update("""
            UPDATE subscriptions
            SET status = 'ACTIVE', past_due_since = NULL, updated_at = NOW()
            WHERE tenant_id = ? AND status = 'PAST_DUE'
            """, tenantId);

        if (restored > 0) {
            EntitlementChanges.of(tenantId);
            // Also restore tenants.status
            jdbc.update("""
                UPDATE tenants SET status = 'ACTIVE', updated_at = NOW()
                WHERE id = ? AND status IN ('PAST_DUE','SUSPENDED')
                """, tenantId);
            log.info("Restored tenant {} from PAST_DUE to ACTIVE after payment", tenantId);
        }

        audit(adminId, adminEmail, "MARK_INVOICE_PAID", "INVOICE",
                invoiceId.toString(), invoiceNum, null);

        notificationService.notifyInvoicePaid(tenantId, tenantName, tenantSlug, invoiceNum, amountStr);
        log.info("Invoice {} marked PAID", invoiceNum);
    }

    /**
     * Void an invoice — cannot be undone.
     */
    @Transactional
    public void voidInvoice(UUID invoiceId, UUID adminId, String adminEmail) {
        Map<String, Object> inv = jdbc.queryForMap(
                "SELECT invoice_number, status FROM admin_tenant_invoices WHERE id = ?", invoiceId);
        if ("PAID".equals(inv.get("status"))) throw new HandyFlowException(
                "Cannot void a PAID invoice", HttpStatus.BAD_REQUEST, "ALREADY_PAID");

        jdbc.update("""
            UPDATE admin_tenant_invoices
            SET status = 'VOID', updated_at = NOW()
            WHERE id = ?
            """, invoiceId);

        audit(adminId, adminEmail, "VOID_INVOICE", "INVOICE",
                invoiceId.toString(), (String) inv.get("invoice_number"), null);
    }

    // ── Query methods ─────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<Map<String, Object>> getInvoices(String tenantSlug, String status,
                                                 int page, int size) {
        StringBuilder sql = new StringBuilder("""
            SELECT i.id, i.invoice_number, i.tenant_name, i.tenant_email,
                   t.slug AS tenant_slug,
                   i.period_label, i.subtotal, i.vat_amount, i.total,
                   i.status, i.sent_at, i.paid_at, i.due_date,
                   i.generated_by_email, i.created_at
            FROM admin_tenant_invoices i
            JOIN tenants t ON t.id = i.tenant_id
            WHERE 1=1
            """);
        List<Object> params = new ArrayList<>();

        if (tenantSlug != null && !tenantSlug.isBlank()) {
            sql.append(" AND t.slug = ?");
            params.add(tenantSlug);
        }
        if (status != null && !status.isBlank()) {
            sql.append(" AND i.status = ?");
            params.add(status);
        }
        sql.append(" ORDER BY i.created_at DESC LIMIT ? OFFSET ?");
        params.add(size);
        params.add(page * size);

        return jdbc.queryForList(sql.toString(), params.toArray());
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getInvoice(UUID id) {
        return jdbc.queryForMap("""
            SELECT i.*, t.slug AS tenant_slug
            FROM admin_tenant_invoices i
            JOIN tenants t ON t.id = i.tenant_id
            WHERE i.id = ?
            """, id);
    }

    @Transactional(readOnly = true)
    public byte[] getInvoicePdf(UUID id) {
        String base64 = jdbc.queryForObject(
                "SELECT pdf_base64 FROM admin_tenant_invoices WHERE id = ?",
                String.class, id);
        if (base64 == null) throw new HandyFlowException(
                "PDF not found for invoice " + id, HttpStatus.NOT_FOUND, "NOT_FOUND");
        return Base64.getDecoder().decode(base64);
    }

    // ── Automated monthly billing ─────────────────────────────────────────────

    /**
     * Runs at 06:00 SAST on the 1st of every month.
     * Generates invoices for all ACTIVE tenants with at least one active module.
     * Marks them SENT immediately (auto-invoicing).
     */
    @Scheduled(cron = "0 0 6 1 * *", zone = "Africa/Johannesburg")
    public void runMonthlyBilling() {
        LocalDate now       = LocalDate.now();
        int       year      = now.getYear();
        int       month     = now.getMonthValue();
        String    period    = YearMonth.of(year, month)
                .format(DateTimeFormatter.ofPattern("MMMM yyyy"));

        log.info("[BILLING-SCHEDULER] Starting monthly billing run for {}", period);

        List<Map<String, Object>> tenants = jdbc.queryForList("""
            SELECT DISTINCT t.slug
            FROM tenants t
            JOIN subscriptions s ON s.tenant_id = t.id
            JOIN tenant_modules tm ON tm.tenant_id = t.id AND tm.status = 'ACTIVE'
            WHERE s.status = 'ACTIVE'
            """);

        int generated = 0, skipped = 0, failed = 0;
        for (Map<String, Object> t : tenants) {
            String slug = (String) t.get("slug");
            try {
                // Use system admin UUID for scheduled runs
                UUID sysAdmin = UUID.fromString("00000000-0000-0000-0000-000000000001");
                Map<String, Object> inv = generateInvoice(slug, year, month,
                        sysAdmin, "billing-scheduler@handyflow.co.za");
                UUID invoiceId = (UUID) inv.get("id");
                sendInvoice(invoiceId, sysAdmin, "billing-scheduler@handyflow.co.za");
                generated++;
            } catch (HandyFlowException e) {
                if ("INVOICE_EXISTS".equals(e.getErrorCode())) { skipped++; continue; }   // a second run, or one made by hand
                failed++;
                log.error("[BILLING-SCHEDULER] Failed for tenant {}: {}", slug, e.getMessage());
            } catch (Exception e) {
                failed++;
                log.error("[BILLING-SCHEDULER] Failed for tenant {}: {}", slug, e.getMessage());
            }
        }

        log.info("[BILLING-SCHEDULER] Completed: {} generated, {} already invoiced, {} failed", generated, skipped, failed);
    }

    // ── PDF generation (HTML template, see resources/documents/platform-invoice.html) ──────────────

    private byte[] generatePdf(String invoiceNumber, String tenantName, String tenantEmail,
                               String periodLabel, LocalDate dueDate,
                               List<Map<String, Object>> modules,
                               BigDecimal subtotal, BigDecimal vat, BigDecimal total) {
        List<PlatformInvoiceModel.Module> billed = modules.stream()
                .map(m -> new PlatformInvoiceModel.Module((String) m.get("name"), "ACTIVE".equals(m.get("status")), (BigDecimal) m.get("monthly_price")))
                .toList();
        PlatformInvoiceModel doc = PlatformInvoiceModel.build(invoiceNumber, tenantName, tenantEmail, periodLabel,
                LocalDate.now(), dueDate, billed, subtotal, vat, vatRateProvider.ratePercent(), total);
        try {
            return renderer.pdf("platform-invoice", Map.of("doc", doc, "brand", DocumentBranding.of("HandyFlow", "NAVY", null, "", false)));
        } catch (Exception e) {
            log.error("PDF generation failed for invoice: {}", e.getMessage(), e);
            throw new HandyFlowException("PDF generation failed", HttpStatus.INTERNAL_SERVER_ERROR, "PDF_ERROR");
        }
    }

    private static HandyFlowException invoiceExists(String number) {
        return new HandyFlowException("This company already has an invoice for that month" + (number == null ? "" : " (" + number + ")")
                + ". Void it first to make a new one.", HttpStatus.CONFLICT, "INVOICE_EXISTS");
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private Map<String, Object> resolveTenant(String slug) {
        try {
            return jdbc.queryForMap("""
                SELECT t.id, t.name, t.email
                FROM tenants t WHERE t.slug = ?
                """, slug);
        } catch (Exception e) {
            throw new HandyFlowException("Tenant not found: " + slug,
                    HttpStatus.NOT_FOUND, "NOT_FOUND");
        }
    }

    private String nextInvoiceNumber() {
        Long seq = jdbc.queryForObject("SELECT nextval('admin_invoice_seq')", Long.class);
        return String.format("HF-INV-%d-%04d", LocalDate.now().getYear(), seq);
    }

    private String fetchTenantName(UUID tenantId) {
        try {
            String name = jdbc.queryForObject(
                    "SELECT name FROM tenants WHERE id = ?", String.class, tenantId);
            return name != null ? name : tenantId.toString();
        } catch (Exception e) { return tenantId.toString(); }
    }

    private String fetchTenantSlug(UUID tenantId) {
        try {
            String slug = jdbc.queryForObject(
                    "SELECT slug FROM tenants WHERE id = ?", String.class, tenantId);
            return slug != null ? slug : "";
        } catch (Exception e) { return ""; }
    }

    private void audit(UUID adminId, String adminEmail, String action,
                       String targetType, String targetId, String targetName,
                       String details) {
        auditRepo.save(AdminAuditLog.create(adminId, adminEmail, action,
                targetType, targetId, targetName, details, null));
    }
}
