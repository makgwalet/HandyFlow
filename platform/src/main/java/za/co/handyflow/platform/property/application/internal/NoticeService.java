package za.co.handyflow.platform.property.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.property.application.internal.LedgerService.LeaseRow;
import za.co.handyflow.platform.property.domain.model.CpaNoticeCalculator;
import za.co.handyflow.platform.property.domain.model.RentEngine;
import za.co.handyflow.platform.property.domain.model.SaCalendar;
import za.co.handyflow.platform.property.dto.DepositDtos.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.TenantSequenceService;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Statutory notices (Consumer Protection Act s14; R-CPA-01..06). The dates are worked out in business days that skip weekends and South
 * African public holidays. Giving a notice records it; sending it by email is the mailer's job (PR-5). A notice outside its window is
 * recorded with a warning, because the landlord may still choose to give it.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NoticeService {

    private final JdbcTemplate jdbc;
    private final LedgerService ledger;
    private final TenantSequenceService sequences;
    private final PropertyService propertyService;

    /** Standard calendar plus any one-off holidays in the platform table. */
    public SaCalendar calendar() {
        Set<LocalDate> extra = new HashSet<>();
        try {
            extra.addAll(jdbc.queryForList("SELECT holiday_date FROM acc_public_holidays", LocalDate.class));
        } catch (Exception e) {
            log.warn("[Property] Public holiday table not readable, using the built-in list only: {}", e.getMessage());
        }
        return SaCalendar.standard().withExtraHolidays(extra);
    }

    private boolean cpaApplies(UUID leaseId) {
        Boolean b = jdbc.queryForObject("SELECT cpa_applies FROM leases WHERE id = ?", Boolean.class, leaseId);
        return b == null || b;
    }

    // ── Status ──────────────────────────────────────────────────────────────

    public CpaStatus status(TenantId tenantId, UUID leaseId) {
        LeaseRow lease = ledger.lease(tenantId, leaseId);
        boolean applies = cpaApplies(leaseId);
        LocalDate end = lease.end();
        if (end == null)
            return new CpaStatus(leaseId, applies, null, null, null, null, 0, null, null, "This lease is month to month. It carries on until either side gives notice.");
        SaCalendar cal = calendar();
        CpaNoticeCalculator.Window w = CpaNoticeCalculator.expiryWindow(end, cal);
        LocalDate today = LocalDate.now();
        NoticeResponse existing = notices(tenantId, leaseId).stream()
                .filter(n -> "CPA_EXPIRY".equals(n.type()) && "GIVEN".equals(n.status()) && end.equals(n.termEnd())).findFirst().orElse(null);
        CpaNoticeCalculator.Timing timing = CpaNoticeCalculator.timing(today, end, cal);
        String msg;
        if (!applies) msg = "The Consumer Protection Act does not apply to this lease, so no statutory notice window is enforced.";
        else if (existing != null) msg = "The expiry notice was given on " + existing.givenOn() + ".";
        else if (timing == CpaNoticeCalculator.Timing.TOO_EARLY) msg = "The notice window opens on " + w.earliest() + ".";
        else if (timing == CpaNoticeCalculator.Timing.IN_WINDOW) msg = "Give the expiry notice by " + w.latest() + ".";
        else msg = "The notice window closed on " + w.latest() + ". The lease will carry on month to month unless the tenant is told otherwise.";
        return new CpaStatus(leaseId, applies, end, w.earliest(), w.latest(), timing.name(),
                CpaNoticeCalculator.businessDaysLeftInWindow(today, end, cal), existing, proposedRent(lease), msg);
    }

    /** The rent that would apply if the lease is renewed: the escalation rate on the current rent, or the current rent. */
    static BigDecimal proposedRent(LeaseRow lease) {
        if (lease.escalationRate() == null || lease.escalationRate().signum() <= 0) return RentEngine.money(lease.rent());
        BigDecimal factor = BigDecimal.ONE.add(lease.escalationRate().divide(BigDecimal.valueOf(100), 6, RoundingMode.HALF_UP));
        return RentEngine.money(lease.rent().multiply(factor));
    }

    // ── Giving notices ──────────────────────────────────────────────────────

    @Transactional
    public NoticeResponse giveExpiryNotice(TenantId tenantId, UUID leaseId, GiveNoticeRequest r, UUID userId) {
        LeaseRow lease = ledger.lease(tenantId, leaseId);
        if (!cpaApplies(leaseId)) throw bad("The Consumer Protection Act does not apply to this lease.", "CPA_NOT_APPLICABLE");
        if (lease.end() == null) throw bad("This lease is month to month and has no end date to give notice of.", "NO_END_DATE");
        LocalDate given = given(r);
        SaCalendar cal = calendar();
        CpaNoticeCalculator.Window w = CpaNoticeCalculator.expiryWindow(lease.end(), cal);
        CpaNoticeCalculator.Timing timing = CpaNoticeCalculator.timing(given, lease.end(), cal);
        String warning = timing == CpaNoticeCalculator.Timing.IN_WINDOW ? null
                : timing == CpaNoticeCalculator.Timing.TOO_EARLY ? "Given too early: the window opens on " + w.earliest() + ". It may not count as notice under the Act."
                : "Given too late: the window closed on " + w.latest() + ". It may not count as notice under the Act.";
        UUID id = UUID.randomUUID();
        int n = jdbc.update("""
                INSERT INTO lease_notices (id, tenant_id, lease_id, notice_type, notice_number, given_on, channel, term_end, window_from, window_to, timing,
                                           proposed_rent, details, created_by)
                VALUES (?, ?, ?, 'CPA_EXPIRY', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT DO NOTHING
                """, id, tenantId.getValue(), leaseId, number(tenantId, given), Date.valueOf(given), channel(r), Date.valueOf(lease.end()),
                Date.valueOf(w.earliest()), Date.valueOf(w.latest()), timing.name(), proposedRent(lease), r.details(), userId);
        if (n == 0) throw new HandyFlowException("An expiry notice has already been given for this term.", HttpStatus.CONFLICT, "NOTICE_EXISTS");
        return notice(tenantId, id, warning);
    }

    @Transactional
    public NoticeResponse giveTenantCancellation(TenantId tenantId, UUID leaseId, GiveNoticeRequest r, UUID userId) {
        LeaseRow lease = ledger.lease(tenantId, leaseId);
        if (lease.end() == null) throw bad("A month-to-month lease ends on the notice period in the lease. This calculator is for fixed terms.", "NO_END_DATE");
        LocalDate given = given(r);
        LocalDate effective = CpaNoticeCalculator.tenantCancellationDate(given, calendar());
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO lease_notices (id, tenant_id, lease_id, notice_type, notice_number, given_on, channel, term_end, effective_date, details, created_by)
                VALUES (?, ?, ?, 'TENANT_CANCELLATION', ?, ?, ?, ?, ?, ?, ?)
                """, id, tenantId.getValue(), leaseId, number(tenantId, given), Date.valueOf(given), channel(r), Date.valueOf(lease.end()),
                Date.valueOf(effective), r.details(), userId);
        return notice(tenantId, id, effective.isAfter(lease.end()) ? null : "The tenant may be charged a reasonable cancellation penalty if the lease provides for it.");
    }

    @Transactional
    public NoticeResponse giveBreachNotice(TenantId tenantId, UUID leaseId, GiveNoticeRequest r, UUID userId) {
        ledger.lease(tenantId, leaseId);
        if (r.details() == null || r.details().isBlank()) throw bad("Describe the breach the tenant must remedy.", "DETAILS");
        LocalDate given = given(r);
        LocalDate deadline = CpaNoticeCalculator.remedyDeadline(given, calendar());
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO lease_notices (id, tenant_id, lease_id, notice_type, notice_number, given_on, channel, effective_date, details, created_by)
                VALUES (?, ?, ?, 'BREACH', ?, ?, ?, ?, ?, ?)
                """, id, tenantId.getValue(), leaseId, number(tenantId, given), Date.valueOf(given), channel(r), Date.valueOf(deadline), r.details().trim(), userId);
        return notice(tenantId, id, null);
    }

    /** Ends the lease for breach. Refused until the tenant's 20 business days to remedy have passed (R-CPA-06). */
    @Transactional
    public void cancelForBreach(TenantId tenantId, UUID leaseId, UUID noticeId) {
        NoticeResponse n = notices(tenantId, leaseId).stream().filter(x -> x.id().equals(noticeId)).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Notice", noticeId.toString()));
        if (!"BREACH".equals(n.type())) throw bad("That is not a breach notice.", "NOT_BREACH");
        if (!LocalDate.now().isAfter(n.effectiveDate()))
            throw new HandyFlowException("The tenant has until " + n.effectiveDate() + " to remedy the breach. The lease cannot be cancelled before then.",
                    HttpStatus.CONFLICT, "REMEDY_PERIOD_RUNNING");
        propertyService.terminateLease(tenantId, leaseId, "Cancelled for breach (notice " + n.number() + " given " + n.givenOn() + ")");
    }

    // ── Reading ─────────────────────────────────────────────────────────────

    public List<NoticeResponse> notices(TenantId tenantId, UUID leaseId) {
        ledger.lease(tenantId, leaseId);
        return jdbc.query(NOTICE_SQL + " WHERE n.lease_id = ? AND n.tenant_id = ? ORDER BY n.given_on DESC, n.created_at DESC", NOTICE_MAPPER, leaseId, tenantId.getValue());
    }

    private NoticeResponse notice(TenantId tenantId, UUID id, String warning) {
        NoticeResponse n = jdbc.query(NOTICE_SQL + " WHERE n.id = ? AND n.tenant_id = ?", NOTICE_MAPPER, id, tenantId.getValue()).get(0);
        return new NoticeResponse(n.id(), n.type(), n.number(), n.givenOn(), n.channel(), n.termEnd(), n.windowFrom(), n.windowTo(), n.timing(),
                n.effectiveDate(), n.proposedRent(), n.details(), n.status(), warning);
    }

    private static final String NOTICE_SQL = """
            SELECT n.id, n.notice_type, n.notice_number, n.given_on, n.channel, n.term_end, n.window_from, n.window_to, n.timing, n.effective_date,
                   n.proposed_rent, n.details, n.status FROM lease_notices n
            """;

    private static LocalDate d(java.sql.ResultSet rs, int i) throws java.sql.SQLException { return rs.getDate(i) == null ? null : rs.getDate(i).toLocalDate(); }

    private static final org.springframework.jdbc.core.RowMapper<NoticeResponse> NOTICE_MAPPER = (rs, i) -> new NoticeResponse(
            rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), d(rs, 4), rs.getString(5), d(rs, 6), d(rs, 7), d(rs, 8), rs.getString(9),
            d(rs, 10), rs.getBigDecimal(11), rs.getString(12), rs.getString(13), null);

    private String number(TenantId tenantId, LocalDate on) {
        return "NT-" + on.getYear() + "-" + String.format("%05d", sequences.nextValue(tenantId, "property-notice"));
    }

    private static LocalDate given(GiveNoticeRequest r) {
        LocalDate g = r.givenOn() != null ? r.givenOn() : LocalDate.now();
        if (g.isAfter(LocalDate.now())) throw bad("The date the notice is given cannot be in the future.", "DATE");
        return g;
    }

    private static String channel(GiveNoticeRequest r) {
        String c = r.channel() == null || r.channel().isBlank() ? "EMAIL" : r.channel().trim().toUpperCase();
        if (!Set.of("EMAIL", "HAND", "REGISTERED_POST", "PORTAL").contains(c)) throw bad("Channel is EMAIL, HAND, REGISTERED_POST or PORTAL.", "CHANNEL");
        return c;
    }

    private static HandyFlowException bad(String msg, String code) { return new HandyFlowException(msg, HttpStatus.BAD_REQUEST, code); }
}
