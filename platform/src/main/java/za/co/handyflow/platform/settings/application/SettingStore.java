package za.co.handyflow.platform.settings.application;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.settings.application.SettingPlaces.At;
import za.co.handyflow.platform.shared.FieldEncryptionService;
import za.co.handyflow.platform.shared.SettingDefinition.Place;
import za.co.handyflow.platform.shared.TenantId;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** Reads and adds lines of setting_versions. Nothing here is cached. */
@Component
@RequiredArgsConstructor
class SettingStore {

    /** @param value what JSON gives: text, number, true or false, a list, or null */
    record Line(UUID id, UUID tenant, String key, UUID entity, UUID unit, int version, String kind, String state, int shape, Object value, Object before, Instant startsAt, UUID change, UUID by, String byName, Instant at,
                String reason, String note) {
        boolean booked() { return state.equals("BOOKED"); }
        boolean isAt(At a) { return java.util.Objects.equals(entity, a.entity()) && java.util.Objects.equals(unit, a.unit()); }
    }

    record New(String key, At at, String kind, String state, int shape, Object value, Object before, boolean secret, Instant startsAt, UUID change, UUID by, String reason) {}

    private static final String LINES = """
            SELECT v.id, v.tenant_id, v.setting_key, v.entity_id, v.unit_id, v.version, v.kind, v.state, v.shape, v.value, v.value_before, v.secret, v.starts_at, v.change_id, v.changed_by,
                   trim(u.first_name || ' ' || u.last_name), v.changed_at, v.reason, v.note
            FROM setting_versions v LEFT JOIN users u ON u.id = v.changed_by AND u.tenant_id = v.tenant_id WHERE\s""";
    /** A booked line of a branch counts from its day on by itself; for the company the job has to write it into the module first, and makes it LIVE. */
    private static final String COUNTS = " AND (v.state = 'LIVE' OR v.state = 'BOOKED' AND v.starts_at <= now() AND (v.entity_id IS NOT NULL OR v.unit_id IS NOT NULL))";

    private final JdbcTemplate jdbc;
    private final FieldEncryptionService encryption;

    /** One save of a company at a time, so that two people who save at the same moment do not both pass the check of the version. */
    void lock(TenantId tenant) { jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended('settings:' || ?, 0))", (rs, i) -> 0, tenant.getValue().toString()); }

    /** The line that counts now for each of the keys and places; at most one each. */
    List<Line> now(TenantId tenant, Collection<String> keys, Collection<At> places) {
        if (keys.isEmpty() || places.isEmpty()) return List.of();
        UUID[] units = places.stream().map(At::unit).filter(java.util.Objects::nonNull).toArray(UUID[]::new), entities = places.stream().map(At::entity).filter(java.util.Objects::nonNull).toArray(UUID[]::new);
        boolean company = places.stream().anyMatch(a -> a.place() == Place.COMPANY);
        return jdbc.query("SELECT DISTINCT ON (setting_key, entity_id, unit_id) * FROM (" + LINES + "v.tenant_id = ? AND v.setting_key = ANY (string_to_array(?, ','))"
                        + " AND (v.unit_id = ANY (string_to_array(?, ',')::uuid[]) OR v.entity_id = ANY (string_to_array(?, ',')::uuid[])" + (company ? " OR v.unit_id IS NULL AND v.entity_id IS NULL" : "") + ")" + COUNTS
                        + ") x ORDER BY setting_key, entity_id, unit_id, starts_at DESC, version DESC",
                (rs, i) -> line(rs), tenant.getValue(), String.join(",", keys), joined(units), joined(entities));
    }

    /** Newest first. */
    List<Line> history(TenantId tenant, String key, At at, int most) {
        return jdbc.query(LINES + "v.tenant_id = ? AND v.setting_key = ? AND v.entity_id IS NOT DISTINCT FROM ?::uuid AND v.unit_id IS NOT DISTINCT FROM ?::uuid ORDER BY v.version DESC LIMIT ?",
                (rs, i) -> line(rs), tenant.getValue(), key, text(at.entity()), text(at.unit()), most);
    }

    List<Line> booked(TenantId tenant, At at) {
        return jdbc.query(LINES + "v.tenant_id = ? AND v.state = 'BOOKED' AND v.starts_at > now() AND v.entity_id IS NOT DISTINCT FROM ?::uuid AND v.unit_id IS NOT DISTINCT FROM ?::uuid ORDER BY v.starts_at, v.version",
                (rs, i) -> line(rs), tenant.getValue(), text(at.entity()), text(at.unit()));
    }

    List<Line> one(TenantId tenant, UUID id) { return jdbc.query(LINES + "v.tenant_id = ? AND v.id = ?", (rs, i) -> line(rs), tenant.getValue(), id); }

    /** Lines whose day has come, of every company. */
    List<Line> due(int most) { return jdbc.query(LINES + "v.state = 'BOOKED' AND v.starts_at <= now() ORDER BY v.starts_at, v.version, v.id LIMIT ?", (rs, i) -> line(rs), most); }

    void add(TenantId tenant, New n) {
        jdbc.update("""
                INSERT INTO setting_versions (tenant_id, setting_key, entity_id, unit_id, version, kind, state, shape, value, value_before, secret, starts_at, change_id, changed_by, reason)
                SELECT ?, ?, ?::uuid, ?::uuid, COALESCE(MAX(version), 0) + 1, ?, ?, ?, ?::jsonb, ?::jsonb, ?, ?, ?, ?, ? FROM setting_versions
                WHERE tenant_id = ? AND setting_key = ? AND entity_id IS NOT DISTINCT FROM ?::uuid AND unit_id IS NOT DISTINCT FROM ?::uuid""",
                tenant.getValue(), n.key(), text(n.at().entity()), text(n.at().unit()), n.kind(), n.state(), n.shape(), kept(n.value(), n.secret()), kept(n.before(), n.secret()), n.secret(),
                OffsetDateTime.ofInstant(n.startsAt(), ZoneOffset.UTC), n.change(), n.by(), n.reason(), tenant.getValue(), n.key(), text(n.at().entity()), text(n.at().unit()));
    }

    /** @return false when somebody was first */
    boolean close(TenantId tenant, UUID id, String state, UUID by, String note) {
        return jdbc.update("UPDATE setting_versions SET state = ?, closed_by = ?, closed_at = now(), note = ? WHERE tenant_id = ? AND id = ? AND state = 'BOOKED'", state, by,
                note == null || note.length() <= 500 ? note : note.substring(0, 500), tenant.getValue(), id) == 1;
    }

    private String kept(Object value, boolean secret) {
        String json = SettingRules.write(value);
        return secret && !json.equals("null") ? SettingRules.write(encryption.encrypt(json)) : json;
    }

    private Object opened(String json, boolean secret) {
        Object v = SettingRules.parse(json);
        return secret && v instanceof String s ? SettingRules.parse(encryption.decrypt(s)) : v;
    }

    private Line line(ResultSet r) throws SQLException {
        return new Line(r.getObject(1, UUID.class), r.getObject(2, UUID.class), r.getString(3), r.getObject(4, UUID.class), r.getObject(5, UUID.class), r.getInt(6), r.getString(7), r.getString(8), r.getInt(9),
                opened(r.getString(10), r.getBoolean(12)), opened(r.getString(11), r.getBoolean(12)), r.getObject(13, OffsetDateTime.class).toInstant(), r.getObject(14, UUID.class), r.getObject(15, UUID.class), r.getString(16),
                r.getObject(17, OffsetDateTime.class).toInstant(), r.getString(18), r.getString(19));
    }

    private static String text(UUID id) { return id == null ? null : id.toString(); }
    private static String joined(UUID[] ids) { return java.util.Arrays.stream(ids).map(UUID::toString).collect(java.util.stream.Collectors.joining(",")); }
}
