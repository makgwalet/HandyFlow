package za.co.handyflow.platform.accountant.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.*;

/** Who owns, directs or benefits from a client, and what a client holds in others. */
@Service
@RequiredArgsConstructor
public class ClientLinkService {

    public record Link(UUID id, UUID otherClientId, String otherName, String kind, BigDecimal percent, String notes, boolean otherHidden) {}
    public record Ended(UUID id, String name, String kind, BigDecimal percent, java.time.LocalDate endedOn) {}
    public record Links(UUID clientId, List<Link> holders, List<Link> holdings, BigDecimal shareholdingUnallocated, List<Ended> ended) {}

    private final JdbcTemplate jdbc;
    private final ClientAccessService access;

    @Transactional(readOnly = true)
    public Links forClient(TenantId tenantId, UUID clientId) {
        access.require(tenantId, clientId);
        UUID t = tenantId.getValue();
        Set<UUID> seeable = visibleIds(tenantId);
        List<Link> holders = new ArrayList<>(), holdings = new ArrayList<>();
        List<ClientLinkRules.Existing> existing = new ArrayList<>();
        jdbc.query("""
                SELECT l.id, l.holder_client_id, COALESCE(c.trading_name, l.holder_name), l.kind, l.percent, l.notes
                  FROM acc_client_links l LEFT JOIN acc_clients c ON c.id = l.holder_client_id
                 WHERE l.tenant_id = ? AND l.entity_client_id = ? AND l.ended_on IS NULL ORDER BY l.kind, 3""", rs -> {
            UUID holder = rs.getObject(2, UUID.class);
            boolean hidden = holder != null && !seeable.contains(holder);
            holders.add(new Link(rs.getObject(1, UUID.class), hidden ? null : holder, hidden ? "A client you do not have access to" : rs.getString(3),
                    rs.getString(4), rs.getBigDecimal(5), rs.getString(6), hidden));
            existing.add(new ClientLinkRules.Existing(holder, holder == null ? rs.getString(3) : null, rs.getString(4), rs.getBigDecimal(5)));
        }, t, clientId);
        jdbc.query("""
                SELECT l.id, l.entity_client_id, c.trading_name, l.kind, l.percent, l.notes
                  FROM acc_client_links l JOIN acc_clients c ON c.id = l.entity_client_id
                 WHERE l.tenant_id = ? AND l.holder_client_id = ? AND l.ended_on IS NULL AND c.deleted_at IS NULL ORDER BY c.trading_name""", rs -> {
            UUID entity = rs.getObject(2, UUID.class);
            boolean hidden = !seeable.contains(entity);
            holdings.add(new Link(rs.getObject(1, UUID.class), hidden ? null : entity, hidden ? "A client you do not have access to" : rs.getString(3),
                    rs.getString(4), rs.getBigDecimal(5), rs.getString(6), hidden));
        }, t, clientId);
        List<Ended> ended = jdbc.query("""
                SELECT l.id, COALESCE(c.trading_name, l.holder_name), l.kind, l.percent, l.ended_on
                  FROM acc_client_links l LEFT JOIN acc_clients c ON c.id = l.holder_client_id
                 WHERE l.tenant_id = ? AND l.entity_client_id = ? AND l.ended_on IS NOT NULL ORDER BY l.ended_on DESC, 2""",
                (rs, i) -> new Ended(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getBigDecimal(4), rs.getDate(5).toLocalDate()), t, clientId);
        return new Links(clientId, holders, holdings, ClientLinkRules.unallocated("SHAREHOLDER", existing), ended);
    }

    @Transactional
    public Links add(TenantId tenantId, UUID entityId, UUID holderClientId, String holderName, String kind, BigDecimal percent, String notes, UUID by) {
        access.require(tenantId, entityId);
        UUID t = tenantId.getValue();
        requireClient(t, entityId);
        if (holderClientId != null) { access.require(tenantId, holderClientId); requireClient(t, holderClientId); }
        List<ClientLinkRules.Existing> existing = jdbc.query(
                "SELECT holder_client_id, holder_name, kind, percent FROM acc_client_links WHERE tenant_id = ? AND entity_client_id = ? AND ended_on IS NULL",
                (rs, i) -> new ClientLinkRules.Existing(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getBigDecimal(4)), t, entityId);
        Map<UUID, Set<UUID>> owns = new HashMap<>();
        jdbc.query("SELECT holder_client_id, entity_client_id FROM acc_client_links WHERE tenant_id = ? AND holder_client_id IS NOT NULL AND ended_on IS NULL AND kind IN ('SHAREHOLDER', 'MEMBER', 'PARTNER')",
                rs -> { owns.computeIfAbsent(rs.getObject(1, UUID.class), k -> new HashSet<>()).add(rs.getObject(2, UUID.class)); }, t);
        String name = holderName == null || holderName.isBlank() ? null : holderName.trim();
        String problem = ClientLinkRules.problem(entityId, holderClientId, name, kind, percent, existing, owns);
        if (problem == null && notes != null && notes.length() > 300) problem = "Keep the notes to 300 characters";
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "BAD_LINK");
        jdbc.update("INSERT INTO acc_client_links (tenant_id, entity_client_id, holder_client_id, holder_name, kind, percent, notes, created_by) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                t, entityId, holderClientId, name, kind, percent, notes == null || notes.isBlank() ? null : notes.trim(), by);
        return forClient(tenantId, entityId);
    }

    @Transactional
    public Links remove(TenantId tenantId, UUID linkId, UUID by) {
        UUID t = tenantId.getValue();
        List<UUID> entity = jdbc.query("SELECT entity_client_id FROM acc_client_links WHERE tenant_id = ? AND id = ?", (rs, i) -> rs.getObject(1, UUID.class), t, linkId);
        if (entity.isEmpty()) throw new ResourceNotFoundException("Client link", linkId.toString());
        access.require(tenantId, entity.get(0));
        Integer checks = jdbc.queryForObject("SELECT COUNT(*) FROM acc_fica_person_checks WHERE tenant_id = ? AND link_id = ?", Integer.class, t, linkId);
        if (checks != null && checks > 0) {
            // A person who has been PEP-checked is part of the FICA record: end the link, do not erase the check with it.
            jdbc.update("UPDATE acc_client_links SET ended_on = CURRENT_DATE, ended_by = ? WHERE tenant_id = ? AND id = ? AND ended_on IS NULL", by, t, linkId);
        } else {
            jdbc.update("DELETE FROM acc_client_links WHERE tenant_id = ? AND id = ?", t, linkId);
        }
        return forClient(tenantId, entity.get(0));
    }

    private Set<UUID> visibleIds(TenantId tenantId) {
        record C(UUID id) {}
        List<C> all = jdbc.query("SELECT id FROM acc_clients WHERE tenant_id = ? AND deleted_at IS NULL", (rs, i) -> new C(rs.getObject(1, UUID.class)), tenantId.getValue());
        Set<UUID> out = new HashSet<>();
        access.visible(tenantId, all, C::id).forEach(c -> out.add(c.id()));
        return out;
    }

    private void requireClient(UUID tenant, UUID clientId) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM acc_clients WHERE id = ? AND tenant_id = ? AND deleted_at IS NULL", Integer.class, clientId, tenant);
        if (n == null || n == 0) throw new ResourceNotFoundException("Client", clientId.toString());
    }
}
