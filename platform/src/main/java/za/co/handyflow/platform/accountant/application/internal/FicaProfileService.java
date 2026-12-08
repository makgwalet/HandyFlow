package za.co.handyflow.platform.accountant.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.accountant.application.internal.FicaProfileRules.Flag;
import za.co.handyflow.platform.accountant.application.internal.FicaProfileRules.Person;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.sql.Date;
import java.time.LocalDate;
import java.util.*;

/** A client's FICA risk profile and the PEP checks on the people linked to it. Records facts; never changes a rating. */
@Service
@RequiredArgsConstructor
public class FicaProfileService {

    public record Profile(String businessType, String country, String relationshipPurpose, String sourceOfFunds, boolean ownersConfirmed,
                          String screeningNote, LocalDate reviewedAt, LocalDate nextReviewDue) {}
    public record PersonView(String linkId, String name, String kind, String percent, String pepStatus, String method, LocalDate checkedOn, String note) {}
    public record Event(String action, String detail, String at) {}
    public record View(UUID clientId, String entityType, Boolean accountableInstitution, Profile profile, List<PersonView> people,
                       List<Flag> flags, String overall, List<Event> history) {}
    public record Settings(Boolean accountableInstitution, String note, String confirmedAt) {}

    private final JdbcTemplate jdbc;
    private final ClientAccessService access;

    @Transactional(readOnly = true)
    public View view(TenantId tenantId, UUID clientId, LocalDate today) {
        access.require(tenantId, clientId);
        UUID t = tenantId.getValue();
        String entityType = jdbc.query("SELECT entity_type FROM acc_clients WHERE id = ? AND tenant_id = ? AND deleted_at IS NULL",
                rs -> rs.next() ? rs.getString(1) : null, clientId, t);
        if (entityType == null) throw new ResourceNotFoundException("Client", clientId.toString());
        Profile p = jdbc.query("""
                SELECT business_type, country_code, relationship_purpose, source_of_funds, owners_confirmed, screening_note, reviewed_at, next_review_due
                  FROM acc_fica_profiles WHERE client_id = ? AND tenant_id = ?""",
                rs -> rs.next() ? new Profile(rs.getString(1), rs.getString(2) == null ? null : rs.getString(2).trim(), rs.getString(3), rs.getString(4), rs.getBoolean(5), rs.getString(6),
                        rs.getTimestamp(7) == null ? null : rs.getTimestamp(7).toLocalDateTime().toLocalDate(), rs.getDate(8) == null ? null : rs.getDate(8).toLocalDate()) : null,
                clientId, t);
        if (p == null) p = new Profile(null, null, null, null, false, null, null, null);
        List<PersonView> people = jdbc.query("""
                SELECT l.id, COALESCE(l.holder_name, hc.trading_name), l.kind, l.percent, pc.pep_status, pc.check_method, pc.checked_on, pc.note
                  FROM acc_client_links l LEFT JOIN acc_clients hc ON hc.id = l.holder_client_id
                  LEFT JOIN acc_fica_person_checks pc ON pc.link_id = l.id
                 WHERE l.tenant_id = ? AND l.entity_client_id = ? AND l.ended_on IS NULL ORDER BY l.created_at""",
                (rs, i) -> new PersonView(rs.getString(1), rs.getString(2), rs.getString(3), rs.getBigDecimal(4) == null ? null : rs.getBigDecimal(4).stripTrailingZeros().toPlainString(),
                        rs.getString(5) == null ? "UNKNOWN" : rs.getString(5), rs.getString(6), rs.getDate(7) == null ? null : rs.getDate(7).toLocalDate(), rs.getString(8)),
                t, clientId);
        List<Person> forRules = people.stream().map(x -> new Person(x.linkId(), x.name(), x.kind(), x.pepStatus(), x.method(), x.checkedOn())).toList();
        List<Flag> flags = FicaProfileRules.flags(entityType, p.businessType(), p.country(), p.relationshipPurpose(), p.sourceOfFunds(), p.ownersConfirmed(), p.nextReviewDue(), forRules, today);
        List<Event> history = jdbc.query("SELECT action, detail, at FROM acc_fica_profile_events WHERE tenant_id = ? AND client_id = ? ORDER BY at DESC LIMIT 50",
                (rs, i) -> new Event(rs.getString(1), rs.getString(2), rs.getTimestamp(3).toInstant().toString()), t, clientId);
        return new View(clientId, entityType, settings(t).accountableInstitution(), p, people, flags, FicaProfileRules.overall(flags), history);
    }

    @Transactional
    public View save(TenantId tenantId, UUID clientId, Profile in, UUID actor, LocalDate today) {
        access.require(tenantId, clientId);
        UUID t = tenantId.getValue();
        List<String> problems = FicaProfileRules.profileProblems(in.businessType(), in.country(), in.relationshipPurpose(), in.sourceOfFunds(), in.screeningNote());
        if (!problems.isEmpty()) throw new HandyFlowException(String.join(" ", problems), HttpStatus.BAD_REQUEST, "FICA_PROFILE_INVALID");
        String country = in.country() == null || in.country().isBlank() ? null : in.country().trim().toUpperCase();
        jdbc.update("""
                INSERT INTO acc_fica_profiles (client_id, tenant_id, business_type, country_code, relationship_purpose, source_of_funds, owners_confirmed, screening_note, next_review_due, updated_by, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, now())
                ON CONFLICT (client_id) DO UPDATE SET business_type = EXCLUDED.business_type, country_code = EXCLUDED.country_code,
                    relationship_purpose = EXCLUDED.relationship_purpose, source_of_funds = EXCLUDED.source_of_funds, owners_confirmed = EXCLUDED.owners_confirmed,
                    screening_note = EXCLUDED.screening_note, next_review_due = COALESCE(EXCLUDED.next_review_due, acc_fica_profiles.next_review_due),
                    updated_by = EXCLUDED.updated_by, updated_at = now()""",
                clientId, t, clean(in.businessType()), country, clean(in.relationshipPurpose()), clean(in.sourceOfFunds()), in.ownersConfirmed(), clean(in.screeningNote()),
                in.nextReviewDue() == null ? null : Date.valueOf(in.nextReviewDue()), actor);
        event(t, clientId, null, "PROFILE_SAVED", "Profile saved" + (country == null ? "" : " (country " + country + ")") + (in.ownersConfirmed() ? "; beneficial owners confirmed" : ""), actor);
        return view(tenantId, clientId, today);
    }

    @Transactional
    public View checkPerson(TenantId tenantId, UUID clientId, UUID linkId, String status, String method, LocalDate checkedOn, String note, UUID actor, LocalDate today) {
        access.require(tenantId, clientId);
        UUID t = tenantId.getValue();
        Integer own = jdbc.queryForObject("SELECT COUNT(*) FROM acc_client_links WHERE id = ? AND tenant_id = ? AND entity_client_id = ?", Integer.class, linkId, t, clientId);
        if (own == null || own == 0) throw new ResourceNotFoundException("Link", linkId.toString());
        List<String> problems = FicaProfileRules.personProblems(status, method, checkedOn, note, today);
        if (!problems.isEmpty()) throw new HandyFlowException(String.join(" ", problems), HttpStatus.BAD_REQUEST, "FICA_PEP_INVALID");
        jdbc.update("""
                INSERT INTO acc_fica_person_checks (link_id, tenant_id, client_id, pep_status, check_method, checked_on, note, checked_by, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, now())
                ON CONFLICT (link_id) DO UPDATE SET pep_status = EXCLUDED.pep_status, check_method = EXCLUDED.check_method, checked_on = EXCLUDED.checked_on,
                    note = EXCLUDED.note, checked_by = EXCLUDED.checked_by, updated_at = now()""",
                linkId, t, clientId, status, "UNKNOWN".equals(status) ? null : method, checkedOn == null ? null : Date.valueOf(checkedOn), clean(note), actor);
        String name = jdbc.queryForObject("SELECT COALESCE(l.holder_name, hc.trading_name) FROM acc_client_links l LEFT JOIN acc_clients hc ON hc.id = l.holder_client_id WHERE l.id = ? AND l.tenant_id = ?", String.class, linkId, t);
        event(t, clientId, linkId, "PERSON_CHECKED", name + ": " + status + (method == null || "UNKNOWN".equals(status) ? "" : " by " + method), actor);
        return view(tenantId, clientId, today);
    }

    /** Marks the profile as looked at today and sets the next review. Does not approve anything. */
    @Transactional
    public View review(TenantId tenantId, UUID clientId, LocalDate nextReview, UUID actor, LocalDate today) {
        access.require(tenantId, clientId);
        UUID t = tenantId.getValue();
        LocalDate next = nextReview != null ? nextReview : FicaProfileRules.defaultNextReview(today);
        if (!next.isAfter(today)) throw new HandyFlowException("The next review must be after today.", HttpStatus.BAD_REQUEST, "FICA_REVIEW_DATE");
        jdbc.update("""
                INSERT INTO acc_fica_profiles (client_id, tenant_id, reviewed_by, reviewed_at, next_review_due, updated_by) VALUES (?, ?, ?, now(), ?, ?)
                ON CONFLICT (client_id) DO UPDATE SET reviewed_by = EXCLUDED.reviewed_by, reviewed_at = now(), next_review_due = EXCLUDED.next_review_due, updated_by = EXCLUDED.updated_by, updated_at = now()""",
                clientId, t, actor, Date.valueOf(next), actor);
        event(t, clientId, null, "REVIEWED", "Profile reviewed; next review " + next, actor);
        return view(tenantId, clientId, today);
    }

    @Transactional(readOnly = true)
    public Settings settings(UUID t) {
        Settings s = jdbc.query("SELECT accountable_institution, note, confirmed_at FROM acc_fica_settings WHERE tenant_id = ?",
                rs -> rs.next() ? new Settings((Boolean) rs.getObject(1), rs.getString(2), rs.getTimestamp(3) == null ? null : rs.getTimestamp(3).toInstant().toString()) : null, t);
        return s != null ? s : new Settings(null, null, null);
    }

    /** Records whether the practice is an accountable institution. Informational: nothing is switched on or off by it. */
    @Transactional
    public Settings confirm(UUID t, boolean accountable, String note, UUID actor) {
        if (note != null && note.length() > 500) throw new HandyFlowException("The note is too long (500 characters at most).", HttpStatus.BAD_REQUEST, "FICA_NOTE_LONG");
        jdbc.update("""
                INSERT INTO acc_fica_settings (tenant_id, accountable_institution, confirmed_by, confirmed_at, note) VALUES (?, ?, ?, now(), ?)
                ON CONFLICT (tenant_id) DO UPDATE SET accountable_institution = EXCLUDED.accountable_institution, confirmed_by = EXCLUDED.confirmed_by,
                    confirmed_at = now(), note = EXCLUDED.note""", t, accountable, actor, clean(note));
        return settings(t);
    }

    private void event(UUID t, UUID clientId, UUID linkId, String action, String detail, UUID actor) {
        jdbc.update("INSERT INTO acc_fica_profile_events (tenant_id, client_id, link_id, action, detail, actor_id) VALUES (?, ?, ?, ?, ?, ?)",
                t, clientId, linkId, action, detail.length() > 600 ? detail.substring(0, 600) : detail, actor);
    }

    private static String clean(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
