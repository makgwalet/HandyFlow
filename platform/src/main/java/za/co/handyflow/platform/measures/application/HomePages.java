package za.co.handyflow.platform.measures.application;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.Measure;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Which measures are on whose home page: the person's own choice, else what an administrator set for their role, else the measures of their daily work.
 * A layout only chooses. What a person may not see is left out each time the page is made, whoever put it there.
 */
@Service
@RequiredArgsConstructor
public class HomePages {

    public enum From { OWN, ROLE, STANDARD }
    /** @param roles the names of the roles whose default this is */
    public record Layout(From from, List<String> roles, List<String> tiles) {}
    /** The name of a measure is no secret; its figures are. So an administrator can arrange a page for a role with figures that they may not see themselves. */
    public record Choice(String key, String module, String name) {}
    /** @param tiles null when nobody set a default. @param mayShow the measures that somebody with only this role can see */
    public record RoleLayout(UUID roleId, String role, List<String> tiles, List<Choice> mayShow) {}

    static final int MOST = 6;

    private final JdbcTemplate jdbc;
    private final Catalogue catalogue;

    /** @param visible what this person may see now, in the usual order */
    @Transactional(readOnly = true)
    public Layout of(Viewer who, List<Measure> visible) {
        List<String> may = visible.stream().map(m -> m.key).toList();
        if (who.person() != null) {
            Optional<List<String>> own = jdbc.query("SELECT tiles FROM home_layouts WHERE tenant_id = ? AND user_id = ?", (rs, i) -> tiles(rs, 1), who.tenant().getValue(), who.person()).stream().findFirst();
            if (own.isPresent()) return new Layout(From.OWN, List.of(), own.get().stream().filter(may::contains).toList());
            record OfRole(String name, List<String> tiles) {}
            List<OfRole> roles = jdbc.query("SELECT DISTINCT r.name, h.tiles FROM user_roles ur JOIN roles r ON r.id = ur.role_id JOIN home_layouts h ON h.role_id = r.id WHERE ur.user_id = ? AND h.tenant_id = ? ORDER BY r.name",
                    (rs, i) -> new OfRole(rs.getString(1), tiles(rs, 2)), who.person(), who.tenant().getValue());
            if (!roles.isEmpty()) {
                // With two roles, the first of each come first.
                Set<String> all = new LinkedHashSet<>();
                for (int i = 0; i < MOST; i++) for (OfRole r : roles) if (i < r.tiles().size() && may.contains(r.tiles().get(i))) all.add(r.tiles().get(i));
                return new Layout(From.ROLE, roles.stream().map(OfRole::name).toList(), all.stream().limit(MOST).toList());
            }
        }
        // A measure that cannot be shown for the branches of this person would only take the place of one that can.
        return new Layout(From.STANDARD, List.of(), visible.stream().filter(m -> !catalogue.cover(who, m, null).none()).limit(MOST).map(m -> m.key).toList());
    }

    @Transactional
    public void save(Viewer who, List<String> tiles) {
        if (who.person() == null) throw new HandyFlowException("Only people of the company have a home page of their own.", HttpStatus.FORBIDDEN, "FORBIDDEN");
        List<String> checked = check(tiles);
        for (String k : checked) catalogue.require(who, k);
        jdbc.update("INSERT INTO home_layouts (tenant_id, user_id, tiles, updated_by) VALUES (?, ?, CAST(? AS text[]), ?) ON CONFLICT (user_id) WHERE user_id IS NOT NULL DO UPDATE SET tiles = EXCLUDED.tiles, updated_by = EXCLUDED.updated_by, updated_at = now()",
                who.tenant().getValue(), who.person(), array(checked), who.person());
    }

    /** Back to the default of the role. */
    @Transactional
    public void forget(Viewer who) { jdbc.update("DELETE FROM home_layouts WHERE tenant_id = ? AND user_id = ?", who.tenant().getValue(), who.person()); }

    // ── For each role ───────────────────────────────────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<RoleLayout> roles(Viewer who) {
        return jdbc.query("""
                SELECT r.id, r.name, h.tiles, ARRAY(SELECT p.name::text FROM role_permissions rp JOIN permissions p ON p.id = rp.permission_id WHERE rp.role_id = r.id)
                  FROM roles r LEFT JOIN home_layouts h ON h.role_id = r.id AND h.tenant_id = r.tenant_id WHERE r.tenant_id = ? ORDER BY r.name""", (rs, i) -> {
            Set<String> held = Set.copyOf(tiles(rs, 4));
            return new RoleLayout(rs.getObject(1, UUID.class), rs.getString(2), rs.getArray(3) == null ? null : tiles(rs, 3), catalogue.all().stream().filter(m -> m.allowed(held)).map(m -> new Choice(m.key, m.module, m.name)).toList());
        }, who.tenant().getValue());
    }

    @Transactional
    public void saveRole(Viewer who, UUID role, List<String> tiles) {
        RoleLayout r = role(who, role);
        List<String> checked = check(tiles);
        for (String k : checked) if (r.mayShow().stream().noneMatch(c -> c.key().equals(k))) throw Periods.refuse("The role " + r.role() + " may not see " + catalogue.known(k).name + ".");
        jdbc.update("INSERT INTO home_layouts (tenant_id, role_id, tiles, updated_by) VALUES (?, ?, CAST(? AS text[]), ?) ON CONFLICT (role_id) WHERE role_id IS NOT NULL DO UPDATE SET tiles = EXCLUDED.tiles, updated_by = EXCLUDED.updated_by, updated_at = now()",
                who.tenant().getValue(), role, array(checked), who.person());
    }

    @Transactional
    public void forgetRole(Viewer who, UUID role) {
        role(who, role);
        jdbc.update("DELETE FROM home_layouts WHERE tenant_id = ? AND role_id = ?", who.tenant().getValue(), role);
    }

    private RoleLayout role(Viewer who, UUID id) { return roles(who).stream().filter(r -> r.roleId().equals(id)).findFirst().orElseThrow(() -> new HandyFlowException("Role not found", HttpStatus.NOT_FOUND, "NOT_FOUND")); }

    private List<String> check(List<String> tiles) {
        List<String> t = tiles == null ? List.of() : tiles;
        if (t.size() > MOST) throw Periods.refuse("A home page has at most " + MOST + " tiles.");
        if (Set.copyOf(t.stream().map(k -> catalogue.known(k).key).toList()).size() != t.size()) throw Periods.refuse("Each tile can be there once.");
        return t;
    }

    /** Keys are checked before this, so they hold no comma, quote or brace. */
    private static String array(List<String> keys) { return "{" + String.join(",", keys) + "}"; }

    private static List<String> tiles(ResultSet rs, int column) throws SQLException { return Arrays.asList((String[]) rs.getArray(column).getArray()); }
}
