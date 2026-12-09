package za.co.handyflow.platform.collectionsagency.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyContactHoursRules.Check;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyContactHoursRules.Settings;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.List;

/** Stores the agency's contact-hours rule and answers "may we contact a debtor at this moment?". */
@Service
@RequiredArgsConstructor
public class CollAgencyContactRuleService {

    private final JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public Settings settings(TenantId tenantId) {
        List<Settings> rows = jdbc.query(
                "SELECT enabled, earliest_hour, latest_hour, allow_sunday, zone, source_note, verified_by_counsel "
                        + "FROM collagency_contact_rules WHERE tenant_id = ?",
                (rs, i) -> new Settings(rs.getBoolean(1), rs.getInt(2), rs.getInt(3), rs.getBoolean(4), rs.getString(5),
                        rs.getString(6), rs.getBoolean(7)), tenantId.getValue());
        return rows.isEmpty() ? CollAgencyContactHoursRules.defaults() : rows.get(0);
    }

    @Transactional
    public Settings save(TenantId tenantId, Settings s) {
        String problem = CollAgencyContactHoursRules.settingsProblem(s);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID_CONTACT_RULE");
        jdbc.update("INSERT INTO collagency_contact_rules (tenant_id, enabled, earliest_hour, latest_hour, allow_sunday, zone, source_note, verified_by_counsel, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, now()) ON CONFLICT (tenant_id) DO UPDATE SET enabled = EXCLUDED.enabled, "
                        + "earliest_hour = EXCLUDED.earliest_hour, latest_hour = EXCLUDED.latest_hour, allow_sunday = EXCLUDED.allow_sunday, "
                        + "zone = EXCLUDED.zone, source_note = EXCLUDED.source_note, verified_by_counsel = EXCLUDED.verified_by_counsel, updated_at = now()",
                tenantId.getValue(), s.enabled(), s.earliestHour(), s.latestHour(), s.allowSunday(), s.zone(), s.sourceNote(), s.verifiedByCounsel());
        return s;
    }

    @Transactional(readOnly = true)
    public Check check(TenantId tenantId, Instant at) {
        return CollAgencyContactHoursRules.check(settings(tenantId), at != null ? at : Instant.now());
    }
}
