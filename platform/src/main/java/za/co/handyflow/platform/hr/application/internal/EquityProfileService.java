package za.co.handyflow.platform.hr.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.hr.domain.model.EquityRules;
import za.co.handyflow.platform.hr.dto.EquityDtos;
import za.co.handyflow.platform.shared.EncryptedBooleanConverter;
import za.co.handyflow.platform.shared.EncryptedStringConverter;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The Employment Equity workforce profile, and the occupational level each person is given. Race and disability are encrypted at rest and read
 * through the decoder, as the other HR reports do. Seeing the profile needs access to sensitive records; setting a level needs HR management.
 */
@Service
@RequiredArgsConstructor
public class EquityProfileService {

    private final JdbcTemplate jdbc;
    private final EmployeeAuditService audit;

    static final String NOTE_WORKSHEET = "A worksheet from what HR has recorded, not an Employment Equity form. Check who counts and the level wording with your equity adviser.";
    static final String NOTE_FOREIGN = "Anyone whose nationality is not South African is counted as a foreign national, whatever their race. Check this against how your adviser counts them.";

    @Transactional(readOnly = true)
    public EquityDtos.Profile profile(TenantId tenantId, LocalDate asOf) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT occupational_level, gender, race, nationality, disability FROM hr_employees " +
                "WHERE tenant_id = ? AND deleted_at IS NULL AND start_date <= ? AND (end_date IS NULL OR end_date > ?)", tenantId.getValue(), asOf, asOf);
        List<EquityRules.Person> people = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            people.add(new EquityRules.Person(str(r.get("occupational_level")), str(r.get("gender")), EncryptedStringConverter.decode(str(r.get("race"))),
                    str(r.get("nationality")), Boolean.TRUE.equals(EncryptedBooleanConverter.read(r.get("disability")))));
        }
        List<EquityRules.Row> profile = EquityRules.profile(people);
        int noLevel = 0, notRecorded = 0;
        for (EquityRules.Row row : profile) if (EquityRules.NOT_SET.equals(row.level())) noLevel = row.total();
        notRecorded = profile.get(profile.size() - 1).counts().get("NOT_RECORDED");
        List<String> notes = new ArrayList<>(List.of(NOTE_WORKSHEET, NOTE_FOREIGN));
        if (noLevel > 0) notes.add(noLevel + " people have no occupational level yet, so they are in the row \"No level set yet\".");
        if (notRecorded > 0) notes.add(notRecorded + " people have no gender, or (for South Africans) no race recorded, so they are in the \"Not recorded\" column.");
        return new EquityDtos.Profile(asOf, EquityRules.COLUMNS, profile.stream().map(x -> new EquityDtos.Row(x.level(), x.label(), x.counts(), x.total(), x.disabled())).toList(),
                noLevel, notRecorded, notes);
    }

    /** The people on the profile with the level each has, so HR can set them. Only the working details: no race, gender or disability. */
    @Transactional(readOnly = true)
    public List<EquityDtos.Person> people(TenantId tenantId, LocalDate asOf) {
        List<EquityDtos.Person> out = new ArrayList<>();
        jdbc.query("SELECT id, first_name, last_name, job_title, department, occupational_level FROM hr_employees " +
                "WHERE tenant_id = ? AND deleted_at IS NULL AND start_date <= ? AND (end_date IS NULL OR end_date > ?) ORDER BY last_name, first_name LIMIT 1000",
                rs -> { out.add(new EquityDtos.Person(rs.getObject("id", UUID.class), rs.getString("first_name") + " " + rs.getString("last_name"),
                        rs.getString("job_title"), rs.getString("department"), rs.getString("occupational_level"))); },
                tenantId.getValue(), asOf, asOf);
        return out;
    }

    @Transactional
    public void setLevel(TenantId tenantId, UUID employeeId, String level, UUID actor) {
        if (actor == null) throw new AccessDeniedException("Your user could not be identified, so this change cannot be recorded.");
        String problem = EquityRules.levelProblem(level);
        if (problem != null) throw new IllegalArgumentException(problem);
        String code = EquityRules.normaliseLevel(level);
        int n = jdbc.update("UPDATE hr_employees SET occupational_level = ? WHERE tenant_id = ? AND id = ? AND deleted_at IS NULL", code, tenantId.getValue(), employeeId);
        if (n == 0) throw new IllegalArgumentException("That employee was not found.");
        audit.record(tenantId, employeeId, "OCCUPATIONAL_LEVEL", code == null ? "Occupational level cleared" : "Occupational level set to " + EquityRules.LEVELS.get(code), actor);
    }

    private static String str(Object o) { return o == null ? null : o.toString(); }
}
