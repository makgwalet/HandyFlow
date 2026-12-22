package za.co.handyflow.platform.hr.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.hr.domain.model.EquityRules;
import za.co.handyflow.platform.hr.domain.model.TrainingReportRules;
import za.co.handyflow.platform.hr.dto.EquityDtos;
import za.co.handyflow.platform.hr.dto.TrainingReportDtos;
import za.co.handyflow.platform.shared.EncryptedBooleanConverter;
import za.co.handyflow.platform.shared.EncryptedStringConverter;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The training report worksheet (HR audit 3.14): who took part in training in a period, from the Training module's own tables (read only, by SQL, so HR
 * does not depend on its code). Race and disability are encrypted at rest and read through the decoder. Nothing is logged and no identity numbers are read.
 */
@Service
@RequiredArgsConstructor
public class TrainingReportService {

    private final JdbcTemplate jdbc;

    static final String NOTE_WORKSHEET = "A worksheet from the sessions recorded in Training, not a Skills Development form. Check what counts as training, and the grouping, with your skills development adviser.";
    static final String NOTE_COUNTED = "Counted: people marked attended, completed or failed on a session that was not cancelled, dated by the day they completed it, or the session's last day. Sessions that are only booked are not.";
    static final String NOTE_COST = "Cost is only what was recorded as costs on the session, shared equally between the people counted on it. A course's list price is never used. Shares are rounded to the cent, so a total can differ by a few cents.";
    static final String NOTE_LEVEL = "The occupational level, gender and race are as HR holds them today, not as they were on the day. Foreign nationals and people with no gender or race recorded are shown in their own columns.";

    public record Built(TrainingReportRules.Result result, LocalDate from, LocalDate to, List<String> notes) {}

    @Transactional(readOnly = true)
    public Built build(TenantId tenantId, LocalDate from, LocalDate to) {
        String bad = EquityRules.periodProblem(from, to);
        if (bad != null) throw new IllegalArgumentException(bad);
        List<TrainingReportRules.Entry> entries = new ArrayList<>();
        jdbc.query("""
                SELECT e.employee_id, e.employee_number_snapshot, e.employee_name_snapshot, e.status,
                       COALESCE((e.completed_at AT TIME ZONE 'Africa/Johannesburg')::date, s.end_date) AS on_date,
                       c.course_code, c.title, c.duration_hours,
                       (SELECT SUM(k.amount) FROM training_session_costs k WHERE k.tenant_id = s.tenant_id AND k.session_id = s.id) AS session_cost,
                       (SELECT COUNT(*) FROM training_enrollments x WHERE x.tenant_id = s.tenant_id AND x.session_id = s.id
                           AND x.status IN ('ATTENDED','COMPLETED','FAILED')) AS participants,
                       h.first_name, h.last_name, h.employee_number, h.occupational_level, h.gender, h.race, h.nationality, h.disability
                FROM training_enrollments e
                JOIN training_sessions s ON s.id = e.session_id AND s.tenant_id = e.tenant_id
                JOIN training_courses c ON c.id = s.course_id AND c.tenant_id = s.tenant_id
                LEFT JOIN hr_employees h ON h.id = e.employee_id AND h.tenant_id = e.tenant_id
                WHERE e.tenant_id = ? AND e.status IN ('ATTENDED','COMPLETED','FAILED') AND s.status <> 'CANCELLED'
                  AND COALESCE((e.completed_at AT TIME ZONE 'Africa/Johannesburg')::date, s.end_date) BETWEEN ? AND ?
                ORDER BY on_date, c.course_code, e.employee_number_snapshot
                """, rs -> {
            String first = rs.getString("first_name"), last = rs.getString("last_name");
            String name = rs.getString("employee_name_snapshot");
            if (name == null || name.isBlank()) name = ((first == null ? "" : first + " ") + (last == null ? "" : last)).trim();
            String number = rs.getString("employee_number_snapshot");
            if (number == null || number.isBlank()) number = rs.getString("employee_number");
            EquityRules.Person person = new EquityRules.Person(rs.getString("occupational_level"), rs.getString("gender"),
                    EncryptedStringConverter.decode(rs.getString("race")), rs.getString("nationality"),
                    Boolean.TRUE.equals(EncryptedBooleanConverter.read(rs.getObject("disability"))));
            entries.add(new TrainingReportRules.Entry(rs.getObject("employee_id", UUID.class), number == null ? "" : number, name, person,
                    rs.getString("course_code"), rs.getString("title"), rs.getObject("on_date", LocalDate.class), rs.getBigDecimal("duration_hours"),
                    rs.getBigDecimal("session_cost"), rs.getInt("participants"), rs.getString("status")));
        }, tenantId.getValue(), from, to);
        TrainingReportRules.Result r = TrainingReportRules.build(entries);
        List<String> notes = new ArrayList<>(List.of(NOTE_WORKSHEET, NOTE_COUNTED, NOTE_COST, NOTE_LEVEL));
        if (r.events() == 0) notes.add("No training was recorded in this period. If the company uses Training, check the period and that sessions are marked attended or completed.");
        if (r.withoutHours() > 0) notes.add(r.withoutHours() + " lines have no duration on the course, so they add no hours.");
        if (r.withoutCost() > 0) notes.add(r.withoutCost() + " lines have no cost recorded on the session, so they add no cost.");
        return new Built(r, from, to, notes);
    }

    @Transactional(readOnly = true)
    public TrainingReportDtos.Worksheet screen(TenantId tenantId, LocalDate from, LocalDate to) {
        Built b = build(tenantId, from, to);
        var r = b.result();
        return new TrainingReportDtos.Worksheet(from, to, EquityRules.COLUMNS, r.peopleGrid().stream().map(TrainingReportService::row).toList(),
                r.eventsGrid().stream().map(TrainingReportService::row).toList(),
                r.levels().stream().map(l -> new TrainingReportDtos.LevelTotal(l.level(), l.label(), l.people(), l.events(), l.hours(), l.cost())).toList(),
                r.courses().stream().map(c -> new TrainingReportDtos.CourseTotal(c.courseCode(), c.courseTitle(), c.people(), c.hours(), c.cost())).toList(),
                r.people(), r.events(), r.totalHours(), r.totalCost(),
                r.lines().stream().map(l -> new TrainingReportDtos.Line(l.employeeNumber(), l.name(), l.level(), l.courseCode(), l.courseTitle(), l.on(), l.hours(), l.cost(), l.status())).toList(),
                b.notes());
    }

    @Transactional(readOnly = true)
    public String csv(TenantId tenantId, LocalDate from, LocalDate to) {
        Built b = build(tenantId, from, to);
        return TrainingReportRules.csv(b.result(), from, to);
    }

    private static EquityDtos.Row row(EquityRules.Row x) { return new EquityDtos.Row(x.level(), x.label(), x.counts(), x.total(), x.disabled()); }
}
