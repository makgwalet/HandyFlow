package za.co.handyflow.platform.auditpractice.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** The firm's register of security compromises. Every query is limited to the firm. */
@Service("auditPracticeSecurityIncidentService")
@RequiredArgsConstructor
public class SecurityIncidentService {

    public record Event(String action, LocalDate onDate, String note, String byName, OffsetDateTime at) {}
    public record Incident(UUID id, String reference, String kind, String description, LocalDate discoveredOn, LocalDate occurredOn, String personalInfo, String status,
                           LocalDate regulatorNotifiedOn, LocalDate subjectsNotifiedOn, String closingNote, String prompt, List<Event> history) {}
    public record CreateBody(String kind, String description, LocalDate discoveredOn, LocalDate occurredOn, String personalInfo) {}
    public record AssessBody(String personalInfo) {}
    public record NotifyBody(String who, LocalDate sentOn, String note) {}
    public record MoveBody(String status, String note) {}

    private static final String SELECT = "SELECT id, reference, kind, description, discovered_on, occurred_on, personal_info, status, regulator_notified_on, subjects_notified_on, closing_note "
            + "FROM ap_security_incidents ";

    private final JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public List<Incident> list(TenantId t) {
        return jdbc.query(SELECT + "WHERE tenant_id = ? ORDER BY discovered_on DESC, reference DESC", (rs, n) -> incident(rs, t), t.getValue());
    }

    @Transactional
    public Incident create(TenantId t, CreateBody b, UUID by) {
        bad(SecurityIncidentRules.createProblem(b.kind(), b.description(), b.discoveredOn(), b.occurredOn(), b.personalInfo(), LocalDate.now()));
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> { }, t.getValue() + ":ap-security-incident");
        Integer next = jdbc.queryForObject("SELECT COALESCE(MAX(CAST(substring(reference from 4) AS int)), 0) + 1 FROM ap_security_incidents WHERE tenant_id = ?", Integer.class, t.getValue());
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO ap_security_incidents (id, tenant_id, reference, kind, description, discovered_on, occurred_on, personal_info, created_by) VALUES (?,?,?,?,?,?,?,?,?)",
                id, t.getValue(), String.format("SI-%04d", next == null ? 1 : next), b.kind(), b.description().trim(), b.discoveredOn(), b.occurredOn(), b.personalInfo(), by);
        log(t, id, "RECORDED", b.discoveredOn(), null, by);
        return one(t, id);
    }

    @Transactional
    public Incident assess(TenantId t, UUID id, AssessBody b, UUID by) {
        Incident i = one(t, id);
        bad(SecurityIncidentRules.assessProblem(i.personalInfo(), b.personalInfo()));
        jdbc.update("UPDATE ap_security_incidents SET personal_info = ? WHERE tenant_id = ? AND id = ?", b.personalInfo(), t.getValue(), id);
        log(t, id, "PERSONAL_INFO_" + b.personalInfo(), null, null, by);
        return one(t, id);
    }

    @Transactional
    public Incident notified(TenantId t, UUID id, NotifyBody b, UUID by) {
        Incident i = one(t, id);
        boolean reg = "REGULATOR".equals(b.who());
        bad(SecurityIncidentRules.notifyProblem(b.who(), i.status(), reg ? i.regulatorNotifiedOn() : i.subjectsNotifiedOn(), i.discoveredOn(), b.sentOn(), LocalDate.now()));
        if ("CLOSED".equals(i.status())) throw new HandyFlowException("A closed incident cannot be changed", HttpStatus.CONFLICT, "STATE");
        jdbc.update(reg ? "UPDATE ap_security_incidents SET regulator_notified_on = ? WHERE tenant_id = ? AND id = ?"
                        : "UPDATE ap_security_incidents SET subjects_notified_on = ? WHERE tenant_id = ? AND id = ?", b.sentOn(), t.getValue(), id);
        log(t, id, reg ? "REGULATOR_NOTIFIED" : "SUBJECTS_NOTIFIED", b.sentOn(), blank(b.note()), by);
        return one(t, id);
    }

    @Transactional
    public Incident move(TenantId t, UUID id, MoveBody b, UUID by) {
        Incident i = one(t, id);
        bad(SecurityIncidentRules.moveProblem(i.status(), b.status(), b.note()));
        jdbc.update("UPDATE ap_security_incidents SET status = ?, closing_note = ? WHERE tenant_id = ? AND id = ?",
                b.status(), "CLOSED".equals(b.status()) ? b.note().trim() : null, t.getValue(), id);
        log(t, id, "CONTAINED".equals(b.status()) ? "CONTAINED" : "CLOSED", null, blank(b.note()), by);
        return one(t, id);
    }

    private Incident one(TenantId t, UUID id) {
        List<Incident> r = jdbc.query(SELECT + "WHERE tenant_id = ? AND id = ?", (rs, n) -> incident(rs, t), t.getValue(), id);
        if (r.isEmpty()) throw new ResourceNotFoundException("SecurityIncident", id.toString());
        return r.get(0);
    }

    private Incident incident(java.sql.ResultSet rs, TenantId t) throws java.sql.SQLException {
        UUID id = rs.getObject(1, UUID.class);
        String status = rs.getString(8), pi = rs.getString(7);
        LocalDate reg = rs.getObject(9, LocalDate.class), subj = rs.getObject(10, LocalDate.class);
        return new Incident(id, rs.getString(2), rs.getString(3), rs.getString(4), rs.getObject(5, LocalDate.class), rs.getObject(6, LocalDate.class), pi, status, reg, subj,
                rs.getString(11), SecurityIncidentRules.prompt(status, pi, reg, subj), history(t, id));
    }

    private List<Event> history(TenantId t, UUID id) {
        return jdbc.query("SELECT e.action, e.on_date, e.note, trim(coalesce(u.first_name,'') || ' ' || coalesce(u.last_name,'')), e.at "
                        + "FROM ap_security_incident_events e LEFT JOIN users u ON u.id = e.by_user WHERE e.tenant_id = ? AND e.incident_id = ? ORDER BY e.at, e.id",
                (rs, i) -> new Event(rs.getString(1), rs.getObject(2, LocalDate.class), rs.getString(3), rs.getString(4), rs.getObject(5, OffsetDateTime.class)), t.getValue(), id);
    }

    private void log(TenantId t, UUID id, String action, LocalDate on, String note, UUID by) {
        jdbc.update("INSERT INTO ap_security_incident_events (tenant_id, incident_id, action, on_date, note, by_user) VALUES (?,?,?,?,?,?)", t.getValue(), id, action, on, note, by);
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    private static void bad(String problem) {
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID");
    }
}
