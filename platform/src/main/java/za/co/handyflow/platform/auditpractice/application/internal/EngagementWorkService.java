package za.co.handyflow.platform.auditpractice.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.BusinessTime;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Engagement letters (versioned, issued by a second person), time entries and the budget of an engagement. Every query is limited to the firm. */
@Service
@RequiredArgsConstructor
public class EngagementWorkService {

    public record Letter(UUID id, int version, String body, String status, UUID createdBy, UUID issuedBy, OffsetDateTime issuedAt,
                         LocalDate signedOn, String signedByName, String signedByTitle, String signedReference) {}
    public record SignBody(LocalDate signedOn, String signedByName, String signedByTitle, String signedReference) {}
    public record TimeEntry(UUID id, UUID userId, String userName, LocalDate workDate, BigDecimal hours, String description, boolean billable) {}
    public record Person(UUID userId, String userName, BigDecimal hours) {}
    public record TimeSummary(BigDecimal budgetHours, BigDecimal budgetFee, BigDecimal hoursLogged, BigDecimal billableHours, Integer usedPercent,
                              List<Person> byPerson, List<TimeEntry> entries) {}
    public record NewTime(LocalDate workDate, BigDecimal hours, String description, Boolean billable) {}

    private final JdbcTemplate jdbc;

    private static LocalDate today() { return BusinessTime.today(BusinessTime.DEFAULT_ZONE, Instant.now()); }

    // ---- engagement letters ----

    @Transactional(readOnly = true)
    public List<Letter> letters(TenantId t, UUID engagementId) {
        status(t, engagementId);
        return jdbc.query("SELECT id, version, body, status, created_by, issued_by, issued_at, signed_on, signed_by_name, signed_by_title, signed_reference "
                        + "FROM ap_engagement_letters WHERE tenant_id = ? AND engagement_id = ? ORDER BY version DESC",
                (rs, i) -> new Letter(rs.getObject(1, UUID.class), rs.getInt(2), rs.getString(3), rs.getString(4), rs.getObject(5, UUID.class), rs.getObject(6, UUID.class),
                        rs.getObject(7, OffsetDateTime.class), rs.getObject(8, LocalDate.class), rs.getString(9), rs.getString(10), rs.getString(11)), t.getValue(), engagementId);
    }

    /** Starts the next version as a draft. Only one letter is open at a time, so a new draft needs the earlier one signed, replaced or removed. */
    @Transactional
    public List<Letter> newLetter(TenantId t, UUID engagementId, String body, UUID by) {
        status(t, engagementId);
        bad(EngagementWorkRules.letterBodyProblem(body));
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> { }, t.getValue() + ":ap-letter:" + engagementId);
        Integer next = jdbc.queryForObject("SELECT COALESCE(MAX(version), 0) + 1 FROM ap_engagement_letters WHERE tenant_id = ? AND engagement_id = ?", Integer.class, t.getValue(), engagementId);
        try {
            jdbc.update("INSERT INTO ap_engagement_letters (tenant_id, engagement_id, version, body, created_by) VALUES (?,?,?,?,?)", t.getValue(), engagementId, next, body.trim(), by);
        } catch (DataIntegrityViolationException e) {
            throw conflict("There is already an open letter for this engagement; sign it, replace it or remove the draft first");
        }
        return letters(t, engagementId);
    }

    @Transactional
    public List<Letter> editDraft(TenantId t, UUID engagementId, UUID letterId, String body) {
        Letter l = letter(t, engagementId, letterId);
        bad(EngagementWorkRules.letterEditProblem(l.status()));
        bad(EngagementWorkRules.letterBodyProblem(body));
        jdbc.update("UPDATE ap_engagement_letters SET body = ? WHERE tenant_id = ? AND id = ?", body.trim(), t.getValue(), letterId);
        return letters(t, engagementId);
    }

    @Transactional
    public List<Letter> removeDraft(TenantId t, UUID engagementId, UUID letterId) {
        Letter l = letter(t, engagementId, letterId);
        bad(EngagementWorkRules.letterEditProblem(l.status()));
        jdbc.update("DELETE FROM ap_engagement_letters WHERE tenant_id = ? AND id = ? AND status = 'DRAFT'", t.getValue(), letterId);
        return letters(t, engagementId);
    }

    /** A second person with an approving role issues the draft. An earlier signed letter becomes superseded. */
    @Transactional
    public List<Letter> issue(TenantId t, UUID engagementId, UUID letterId, UUID by) {
        String engStatus = status(t, engagementId);
        Letter l = letter(t, engagementId, letterId);
        if (!EngagementWorkRules.DRAFT.equals(l.status())) throw conflict("Only a draft can be issued");
        bad(EngagementWorkRules.letterIssueProblem(engStatus, l.createdBy(), by, firmRoles(t, by)));
        jdbc.update("UPDATE ap_engagement_letters SET status = 'SUPERSEDED', superseded_at = now() WHERE tenant_id = ? AND engagement_id = ? AND status = 'SIGNED'", t.getValue(), engagementId);
        jdbc.update("UPDATE ap_engagement_letters SET status = 'ISSUED', issued_by = ?, issued_at = now() WHERE tenant_id = ? AND id = ?", by, t.getValue(), letterId);
        return letters(t, engagementId);
    }

    @Transactional
    public List<Letter> recordSigned(TenantId t, UUID engagementId, UUID letterId, SignBody s) {
        status(t, engagementId);
        Letter l = letter(t, engagementId, letterId);
        bad(EngagementWorkRules.letterSignProblem(l.status(), s.signedOn(), s.signedByName(), today()));
        jdbc.update("UPDATE ap_engagement_letters SET status = 'SIGNED', signed_on = ?, signed_by_name = ?, signed_by_title = ?, signed_reference = ? WHERE tenant_id = ? AND id = ?",
                s.signedOn(), s.signedByName().trim(), blank(s.signedByTitle()), blank(s.signedReference()), t.getValue(), letterId);
        return letters(t, engagementId);
    }

    private Letter letter(TenantId t, UUID engagementId, UUID letterId) {
        return letters(t, engagementId).stream().filter(x -> x.id().equals(letterId)).findFirst().orElseThrow(() -> new ResourceNotFoundException("Letter", letterId.toString()));
    }

    // ---- budget and time ----

    @Transactional
    public TimeSummary setBudget(TenantId t, UUID engagementId, BigDecimal hours, BigDecimal fee, UUID by) {
        status(t, engagementId);
        bad(EngagementWorkRules.budgetProblem(hours, fee));
        jdbc.update("INSERT INTO ap_engagement_budget (engagement_id, tenant_id, budget_hours, budget_fee, updated_by) VALUES (?,?,?,?,?) "
                        + "ON CONFLICT (engagement_id) DO UPDATE SET budget_hours = EXCLUDED.budget_hours, budget_fee = EXCLUDED.budget_fee, updated_by = EXCLUDED.updated_by, updated_at = now() "
                        + "WHERE ap_engagement_budget.tenant_id = EXCLUDED.tenant_id",
                engagementId, t.getValue(), hours, fee, by);
        return summary(t, engagementId);
    }

    @Transactional(readOnly = true)
    public TimeSummary summary(TenantId t, UUID engagementId) {
        status(t, engagementId);
        List<BigDecimal[]> b = jdbc.query("SELECT budget_hours, budget_fee FROM ap_engagement_budget WHERE tenant_id = ? AND engagement_id = ?",
                (rs, i) -> new BigDecimal[]{rs.getBigDecimal(1), rs.getBigDecimal(2)}, t.getValue(), engagementId);
        List<TimeEntry> entries = jdbc.query("SELECT te.id, te.user_id, trim(coalesce(u.first_name,'') || ' ' || coalesce(u.last_name,'')), te.work_date, te.hours, te.description, te.billable "
                        + "FROM ap_time_entries te LEFT JOIN users u ON u.id = te.user_id WHERE te.tenant_id = ? AND te.engagement_id = ? ORDER BY te.work_date DESC, te.created_at DESC",
                (rs, i) -> new TimeEntry(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getObject(4, LocalDate.class), rs.getBigDecimal(5), rs.getString(6), rs.getBoolean(7)),
                t.getValue(), engagementId);
        BigDecimal total = BigDecimal.ZERO, billable = BigDecimal.ZERO;
        java.util.Map<UUID, Person> people = new java.util.LinkedHashMap<>();
        for (TimeEntry e : entries) {
            total = total.add(e.hours());
            if (e.billable()) billable = billable.add(e.hours());
            Person p = people.get(e.userId());
            people.put(e.userId(), new Person(e.userId(), e.userName(), (p == null ? BigDecimal.ZERO : p.hours()).add(e.hours())));
        }
        BigDecimal bh = b.isEmpty() ? null : b.get(0)[0];
        BigDecimal bf = b.isEmpty() ? null : b.get(0)[1];
        return new TimeSummary(bh, bf, total, billable, EngagementWorkRules.usedPercent(total, bh), new java.util.ArrayList<>(people.values()), entries);
    }

    /** A person logs their own time, on an engagement they are on the team of, while it is running. */
    @Transactional
    public TimeSummary logTime(TenantId t, UUID engagementId, NewTime n, UUID user) {
        String engStatus = status(t, engagementId);
        bad(EngagementWorkRules.timeStatusProblem(engStatus));
        bad(EngagementWorkRules.hoursProblem(n.hours()));
        bad(EngagementWorkRules.workDateProblem(n.workDate(), today()));
        Integer onTeam = jdbc.queryForObject("SELECT COUNT(*) FROM ap_engagement_team tm JOIN ap_members m ON m.id = tm.member_id WHERE tm.tenant_id = ? AND tm.engagement_id = ? AND tm.active AND m.user_id = ?",
                Integer.class, t.getValue(), engagementId, user);
        if (onTeam == null || onTeam == 0) throw new HandyFlowException("Only people on the engagement team log time to it", HttpStatus.FORBIDDEN, "NOT_ON_TEAM");
        // The day's total is checked under a lock so two entries made at once cannot together pass 24 hours.
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> { }, t.getValue() + ":ap-time:" + user + ":" + n.workDate());
        BigDecimal already = jdbc.queryForObject("SELECT COALESCE(SUM(hours), 0) FROM ap_time_entries WHERE tenant_id = ? AND user_id = ? AND work_date = ?", BigDecimal.class, t.getValue(), user, n.workDate());
        bad(EngagementWorkRules.dayTotalProblem(already == null ? BigDecimal.ZERO : already, n.hours()));
        jdbc.update("INSERT INTO ap_time_entries (tenant_id, engagement_id, user_id, work_date, hours, description, billable) VALUES (?,?,?,?,?,?,?)",
                t.getValue(), engagementId, user, n.workDate(), n.hours(), blank(n.description()), n.billable() == null || n.billable());
        return summary(t, engagementId);
    }

    /** People remove only their own entries, and only while the engagement is running. */
    @Transactional
    public TimeSummary removeTime(TenantId t, UUID engagementId, UUID entryId, UUID user) {
        bad(EngagementWorkRules.timeStatusProblem(status(t, engagementId)));
        int n = jdbc.update("DELETE FROM ap_time_entries WHERE tenant_id = ? AND engagement_id = ? AND id = ? AND user_id = ?", t.getValue(), engagementId, entryId, user);
        if (n == 0) throw new ResourceNotFoundException("TimeEntry", entryId.toString());
        return summary(t, engagementId);
    }

    // ---- helpers ----

    private String status(TenantId t, UUID engagementId) {
        List<String> s = jdbc.query("SELECT status FROM ap_engagements WHERE tenant_id = ? AND id = ?", (rs, i) -> rs.getString(1), t.getValue(), engagementId);
        if (s.isEmpty()) throw new ResourceNotFoundException("Engagement", engagementId.toString());
        return s.get(0);
    }

    private List<String> firmRoles(TenantId t, UUID user) {
        return jdbc.query("SELECT role FROM ap_members WHERE tenant_id = ? AND user_id = ? AND active", (rs, i) -> rs.getString(1), t.getValue(), user);
    }

    private static void bad(String problem) {
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID");
    }

    private static HandyFlowException conflict(String message) { return new HandyFlowException(message, HttpStatus.CONFLICT, "STATE"); }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
