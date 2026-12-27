package za.co.handyflow.platform.property.application.internal;

import za.co.handyflow.platform.shared.ListRequest;
import za.co.handyflow.platform.shared.ListQuery;
import za.co.handyflow.platform.shared.ListPages;
import za.co.handyflow.platform.shared.ListPage;
import org.springframework.beans.factory.annotation.Autowired;
import lombok.RequiredArgsConstructor;
import za.co.handyflow.platform.property.domain.model.PropertyScopeRules;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.property.domain.model.Lease;
import za.co.handyflow.platform.property.domain.repository.LeaseRepository;
import za.co.handyflow.platform.property.domain.repository.PropPortalAccessGrantRepository;
import za.co.handyflow.platform.property.dto.DepositDtos.DepositStatement;
import za.co.handyflow.platform.property.dto.LedgerDtos.LedgerResponse;
import za.co.handyflow.platform.property.dto.PortalAccountDtos.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * The tenant's side of the rent account: ledger, documents, notices, deposit, maintenance requests, contact details. Every method
 * proves the portal user holds an active grant for THIS lease first, and works only with that lease's rows. After the lease ends the
 * tenant can still read and download but cannot act (R-PRT-04).
 */
@Service
@RequiredArgsConstructor
public class PropPortalAccountService {

    @Autowired(required = false)
    private ListPages pages;

    private final PropPortalAccessGrantRepository grantRepo;
    private final LeaseRepository leaseRepository;
    private final LedgerService ledger;
    private final DepositService deposits;
    private final PropertyDocumentService documents;
    private final PropertyMailer mailer;
    private final TenantFacade tenantFacade;
    private final JdbcTemplate jdbc;
    private final PropertyScopeService scope;

    // ── Access ──────────────────────────────────────────────────────────────

    private Lease access(UUID portalUserId, UUID leaseId) {
        grantRepo.findActiveGrant(portalUserId, leaseId)
                .orElseThrow(() -> new HandyFlowException("You don't have access to this lease", HttpStatus.FORBIDDEN, "NO_ACCESS"));
        return leaseRepository.findLiveById(leaseId).orElseThrow(() -> new HandyFlowException("Lease not found", HttpStatus.NOT_FOUND, "NOT_FOUND"));
    }

    private Lease actable(UUID portalUserId, UUID leaseId) {
        Lease l = access(portalUserId, leaseId);
        if (!l.isActive()) throw new HandyFlowException("This lease has ended, so it can be viewed but not changed.", HttpStatus.FORBIDDEN, "LEASE_ENDED");
        return l;
    }

    private static TenantId tenantOf(Lease l) { return l.getTenantId(); }

    // ── Reading ─────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public LandlordInfo landlord(UUID portalUserId, UUID leaseId) {
        Lease l = access(portalUserId, leaseId);
        TenantDetails t = tenantFacade.findTenantDetails(tenantOf(l)).orElse(null);
        return new LandlordInfo(t == null ? "Your landlord" : t.companyName(), t == null ? null : t.phone(), t == null ? null : t.email(), !l.isActive());
    }

    @Transactional(readOnly = true)
    public LedgerResponse account(UUID portalUserId, UUID leaseId) {
        Lease l = access(portalUserId, leaseId);
        return ledger.ledger(tenantOf(l), leaseId);
    }

    @Transactional(readOnly = true)
    public DepositStatement deposit(UUID portalUserId, UUID leaseId) {
        Lease l = access(portalUserId, leaseId);
        return deposits.statement(tenantOf(l), leaseId, LocalDate.now());
    }

    @Transactional(readOnly = true)
    public byte[] statementPdf(UUID portalUserId, UUID leaseId, LocalDate from, LocalDate to) {
        return documents.statementPdf(tenantOf(access(portalUserId, leaseId)), leaseId, from, to);
    }

    @Transactional(readOnly = true)
    public byte[] receiptPdf(UUID portalUserId, UUID leaseId, UUID receiptId) {
        return documents.receiptPdf(tenantOf(access(portalUserId, leaseId)), leaseId, receiptId);
    }

    @Transactional(readOnly = true)
    public byte[] invoicePdf(UUID portalUserId, UUID leaseId, UUID chargeId) {
        return documents.invoicePdf(tenantOf(access(portalUserId, leaseId)), leaseId, chargeId);
    }

    @Transactional(readOnly = true)
    public byte[] depositPdf(UUID portalUserId, UUID leaseId) {
        return documents.depositPdf(tenantOf(access(portalUserId, leaseId)), leaseId);
    }

    // ── Notices ─────────────────────────────────────────────────────────────

    /** Notices the landlord has emailed or given through the portal. Notes written for staff only are not shown. */
    @Transactional(readOnly = true)
    public List<PortalNotice> notices(UUID portalUserId, UUID leaseId) {
        Lease l = access(portalUserId, leaseId);
        return jdbc.query("""
                SELECT id, notice_type, notice_number, given_on, term_end, effective_date, proposed_rent, details, acknowledged_at
                  FROM lease_notices WHERE lease_id = ? AND tenant_id = ? AND status = 'GIVEN' AND notice_type <> 'TENANT_CANCELLATION'
                   AND (sent_at IS NOT NULL OR channel = 'PORTAL') ORDER BY given_on DESC, created_at DESC
                """, (rs, i) -> new PortalNotice(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getDate(4).toLocalDate(),
                rs.getDate(5) == null ? null : rs.getDate(5).toLocalDate(), rs.getDate(6) == null ? null : rs.getDate(6).toLocalDate(), rs.getBigDecimal(7),
                "BREACH".equals(rs.getString(2)) ? rs.getString(8) : null, rs.getTimestamp(9) == null ? null : rs.getTimestamp(9).toLocalDateTime()),
                leaseId, tenantOf(l).getValue());
    }

    /** The tenant confirms they have read a notice. This is a receipt of reading, not agreement. */
    @Transactional
    public void acknowledge(UUID portalUserId, UUID leaseId, UUID noticeId) {
        Lease l = actable(portalUserId, leaseId);
        int n = jdbc.update("UPDATE lease_notices SET acknowledged_at = COALESCE(acknowledged_at, now()) WHERE id = ? AND lease_id = ? AND tenant_id = ? AND status = 'GIVEN'",
                noticeId, leaseId, tenantOf(l).getValue());
        if (n == 0) throw new ResourceNotFoundException("Notice", noticeId.toString());
    }

    @Transactional
    public byte[] noticePdf(UUID portalUserId, UUID leaseId, UUID noticeId) {
        Lease l = access(portalUserId, leaseId);
        boolean visible = notices(portalUserId, leaseId).stream().anyMatch(n -> n.id().equals(noticeId));
        if (!visible) throw new ResourceNotFoundException("Notice", noticeId.toString());
        return documents.noticePdf(tenantOf(l), leaseId, noticeId);
    }

    // ── Contact details ─────────────────────────────────────────────────────

    @Transactional
    public void updateProfile(UUID portalUserId, UUID leaseId, ProfileRequest r) {
        Lease l = actable(portalUserId, leaseId);
        if ((r.phone() == null || r.phone().isBlank()) && (r.email() == null || r.email().isBlank()))
            throw new HandyFlowException("Enter a phone number or an email address.", HttpStatus.BAD_REQUEST, "NOTHING_TO_UPDATE");
        jdbc.update("UPDATE leases SET lessee_phone = COALESCE(?, lessee_phone), lessee_email = COALESCE(?, lessee_email), updated_at = now() WHERE id = ? AND tenant_id = ?",
                blank(r.phone()), blank(r.email()), leaseId, tenantOf(l).getValue());
    }

    // ── Maintenance ─────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<MaintenanceRow> myRequests(UUID portalUserId, UUID leaseId) {
        Lease l = access(portalUserId, leaseId);
        return rows("WHERE m.lease_id = ? AND m.tenant_id = ?", leaseId, tenantOf(l).getValue());
    }

    @Transactional
    public MaintenanceRow createRequest(UUID portalUserId, UUID leaseId, MaintenanceCreate r) {
        Lease l = actable(portalUserId, leaseId);
        Integer open = jdbc.queryForObject("SELECT count(*) FROM maintenance_requests WHERE lease_id = ? AND status IN ('OPEN','IN_PROGRESS')", Integer.class, leaseId);
        if (open != null && open >= 20) throw new HandyFlowException("You have 20 open requests already. Please wait for some to be dealt with.", HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_REQUESTS");
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO maintenance_requests (id, tenant_id, lease_id, unit_id, title, description, category, urgent, reported_by) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                id, tenantOf(l).getValue(), leaseId, l.getUnitId(), r.title().trim(), blank(r.description()), r.category() == null ? "OTHER" : r.category(), Boolean.TRUE.equals(r.urgent()), portalUserId);
        MaintenanceRow row = rows("WHERE m.id = ?", id).get(0);
        notifyStaff(tenantOf(l), l, row);
        return row;
    }

    @Transactional
    public void cancelRequest(UUID portalUserId, UUID leaseId, UUID requestId) {
        Lease l = actable(portalUserId, leaseId);
        int n = jdbc.update("UPDATE maintenance_requests SET status = 'CANCELLED', updated_at = now() WHERE id = ? AND lease_id = ? AND tenant_id = ? AND status = 'OPEN'",
                requestId, leaseId, tenantOf(l).getValue());
        if (n == 0) throw new HandyFlowException("Only a request that nobody has started on can be cancelled.", HttpStatus.CONFLICT, "NOT_CANCELLABLE");
    }

    // Staff side
    @Transactional(readOnly = true)
    public List<MaintenanceRow> staffList(TenantId tenantId, String status) {
        List<UUID> only = scope.allowed(tenantId);
        String limit = only.isEmpty() ? "" : " AND m.lease_id IN (SELECT ls.id FROM leases ls JOIN property_units pu ON pu.id = ls.unit_id WHERE pu.property_id IN (" + PropertyScopeRules.placeholders(only.size()) + "))";
        boolean all = status == null || status.isBlank();
        java.util.List<Object> args = new java.util.ArrayList<>();
        args.add(tenantId.getValue());
        if (!all) args.add(status);
        args.addAll(only);
        String order = all ? " ORDER BY CASE m.status WHEN 'OPEN' THEN 0 WHEN 'IN_PROGRESS' THEN 1 ELSE 2 END, m.urgent DESC, m.created_at DESC"
                           : " ORDER BY m.urgent DESC, m.created_at DESC";
        return rows("WHERE m.tenant_id = ?" + (all ? "" : " AND m.status = ?") + limit + order, args.toArray());
    }

    @Transactional
    public MaintenanceRow staffUpdate(TenantId tenantId, UUID id, MaintenanceUpdate u) {
        int n = jdbc.update("""
                UPDATE maintenance_requests SET status = COALESCE(?, status), staff_note = COALESCE(?, staff_note), updated_at = now(),
                       resolved_at = CASE WHEN COALESCE(?, status) IN ('DONE','CANCELLED') THEN COALESCE(resolved_at, now()) ELSE NULL END
                 WHERE id = ? AND tenant_id = ?
                """, u.status(), blank(u.staffNote()), u.status(), id, tenantId.getValue());
        if (n == 0) throw new ResourceNotFoundException("Maintenance request", id.toString());
        return rows("WHERE m.id = ?", id).get(0);
    }

    // ── Helpers ─────────────────────────────────────────────────────────────

    private List<MaintenanceRow> rows(String where, Object... args) {
        String order = where.contains("ORDER BY") ? "" : " ORDER BY m.created_at DESC";
        return jdbc.query("""
                SELECT m.id, m.lease_id, l.lessee_name, COALESCE(u.unit_number, ''), m.title, m.description, m.category, m.urgent, m.status, m.staff_note, m.created_at, m.resolved_at
                  FROM maintenance_requests m JOIN leases l ON l.id = m.lease_id LEFT JOIN property_units u ON u.id = m.unit_id
                """ + where + order, (rs, i) -> new MaintenanceRow(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getString(5),
                rs.getString(6), rs.getString(7), rs.getBoolean(8), rs.getString(9), rs.getString(10), rs.getTimestamp(11).toLocalDateTime(),
                rs.getTimestamp(12) == null ? null : rs.getTimestamp(12).toLocalDateTime()), args);
    }

    private void notifyStaff(TenantId tenantId, Lease l, MaintenanceRow row) {
        String to = mailer.staffAddress(tenantId);
        if (to == null) return;
        String subject = (row.urgent() ? "URGENT maintenance request: " : "Maintenance request: ") + row.title();
        String html = PropertyEmailText.digest(mailer.fromName(tenantId), LocalDate.now().toString(), List.of(new PropertyEmailText.DigestSection(subject, List.of(
                row.lessee() + (row.unit().isBlank() ? "" : ", unit " + row.unit()), row.category().toLowerCase(), row.description() == null ? "No description" : row.description()))));
        mailer.send(tenantId, l.getId(), "MAINTENANCE", row.id(), null, to, subject, html, null);
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    // ── One page at a time ──────────────────────────────────────────────────────

    /** {@link #staffList}, one page at a time: open and urgent first. */
    @Transactional(readOnly = true)
    public ListPage<MaintenanceRow> staffPage(TenantId tenantId, String status, ListRequest ask) {
        List<UUID> only = scope.allowed(tenantId);
        ListQuery query = ListQuery.of("maintenance_requests", tenantId).and("r.status = ?", status);
        if (!only.isEmpty()) query.and("r.lease_id IN (SELECT ls.id FROM leases ls JOIN property_units pu ON pu.id = ls.unit_id WHERE pu.property_id = ANY(string_to_array(?, ',')::uuid[]))", ListQuery.joined(only));
        return pages.page(query.search("r.title", "r.description")
                        .by("urgency", ListQuery.Key.number("CASE r.status WHEN 'OPEN' THEN 0 WHEN 'IN_PROGRESS' THEN 1 ELSE 2 END"), ListQuery.Key.number("CASE WHEN r.urgent THEN 0 ELSE 1 END"), ListQuery.Key.newestFirst("r.created_at"))
                        .newest("createdAt", ListQuery.Key.time("r.created_at")),
                ask, ids -> rows("WHERE m.tenant_id = ? AND m.id = ANY(string_to_array(?, ',')::uuid[])", tenantId.getValue(), ListQuery.joined(ids)), MaintenanceRow::id, found -> found);
    }
}
