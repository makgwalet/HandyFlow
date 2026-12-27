package za.co.handyflow.platform.settings.application;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.SettingDefinition.Place;
import za.co.handyflow.platform.shared.TenantId;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** The company, its legal entities and its branches and sites, and what is above each. Read fresh every time, so moving a branch counts at once. */
@Component
@RequiredArgsConstructor
public class SettingPlaces {

    /** @param id null for the company */
    public record At(Place place, UUID id, String name) {
        public static final At COMPANY = new At(Place.COMPANY, null, null);
        UUID entity() { return place == Place.ENTITY ? id : null; }
        UUID unit() { return place == Place.UNIT ? id : null; }
        public String text() { return id == null ? place.name() : place + ":" + id; }
    }

    /** @param parentId the unit above, or null */
    public record Unit(UUID id, UUID parentId, UUID entityId, String type, String name) {}

    public record Entity(UUID id, String name) {}

    private final JdbcTemplate jdbc;

    /** COMPANY, ENTITY:{id} or UNIT:{id}. One of another company, or closed, is not found. */
    At find(TenantId tenant, String scope) {
        if (scope == null || scope.isBlank() || scope.equals("COMPANY")) return At.COMPANY;
        String[] part = scope.split(":", 2);
        UUID id = null;
        try { id = part.length == 2 ? UUID.fromString(part[1]) : null; } catch (IllegalArgumentException e) { /* not found, below */ }
        List<String> name = id == null ? List.of() : switch (part[0]) {
            case "UNIT" -> jdbc.queryForList("SELECT name FROM org_units WHERE tenant_id = ? AND id = ? AND active", String.class, tenant.getValue(), id);
            case "ENTITY" -> jdbc.queryForList("SELECT legal_name FROM legal_entities WHERE tenant_id = ? AND id = ? AND status = 'ACTIVE'", String.class, tenant.getValue(), id);
            default -> List.of();
        };
        if (name.isEmpty()) throw notFound();
        return new At(Place.valueOf(part[0]), id, name.get(0));
    }

    static HandyFlowException notFound() { return new HandyFlowException("Not found", HttpStatus.NOT_FOUND, "NOT_FOUND"); }

    /** From the nearest to the farthest: the place itself, the units above a unit, and the legal entity of the first of them that has one. The company is not in it. */
    List<At> above(TenantId tenant, At at) {
        if (at.unit() == null) return at.entity() == null ? List.of() : List.of(at);
        List<At> out = new ArrayList<>();
        UUID[] entity = {null};
        jdbc.query("""
                WITH RECURSIVE up (id, parent_id, entity_id, name, step, seen) AS (
                    SELECT id, parent_id, entity_id, name, 0, ARRAY[id] FROM org_units WHERE tenant_id = ? AND id = ?
                    UNION ALL SELECT o.id, o.parent_id, o.entity_id, o.name, u.step + 1, u.seen || o.id FROM org_units o JOIN up u ON o.id = u.parent_id
                    WHERE o.tenant_id = ? AND NOT o.id = ANY (u.seen))
                SELECT id, entity_id, name FROM up ORDER BY step""", (rs, i) -> {
            out.add(new At(Place.UNIT, rs.getObject(1, UUID.class), rs.getString(3)));
            if (entity[0] == null) entity[0] = rs.getObject(2, UUID.class);
            return 0;
        }, tenant.getValue(), at.id(), tenant.getValue());
        if (entity[0] != null) jdbc.queryForList("SELECT legal_name FROM legal_entities WHERE tenant_id = ? AND id = ?", String.class, tenant.getValue(), entity[0])
                .forEach(n -> out.add(new At(Place.ENTITY, entity[0], n)));
        return out;
    }

    List<Unit> units(TenantId tenant) {
        return jdbc.query("SELECT id, parent_id, entity_id, type, name FROM org_units WHERE tenant_id = ? AND active ORDER BY lower(name), id",
                (rs, i) -> new Unit(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), rs.getString(4), rs.getString(5)), tenant.getValue());
    }

    List<Entity> entities(TenantId tenant) {
        return jdbc.query("SELECT id, legal_name FROM legal_entities WHERE tenant_id = ? AND status = 'ACTIVE' ORDER BY lower(legal_name), id",
                (rs, i) -> new Entity(rs.getObject(1, UUID.class), rs.getString(2)), tenant.getValue());
    }
}
