package za.co.handyflow.platform.bookkeeping.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The deadlines the practice tracks for each client, and when each is next due. */
@Service
@RequiredArgsConstructor
public class BkComplianceService {

    public static final int LOOKBACK_DAYS = 90;

    private final JdbcTemplate jdbc;
    private final BkClientAccessService access;
    private final AuditTrailFacade trail;

    public record Item(UUID id, UUID clientId, String name, String frequency, Integer dueDay, Integer anchorMonth, LocalDate dueDate, boolean active) {}
    public record ItemRequest(String name, String frequency, Integer dueDay, Integer anchorMonth, LocalDate dueDate) {}
    public record DoneRequest(LocalDate dueDate, String note) {}
    public record Entry(UUID itemId, UUID clientId, String clientName, String name, String frequency, LocalDate dueDate, String state, Instant doneAt) {}

    private void requireClient(TenantId tenantId, UUID clientId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM bk_clients WHERE id = ? AND tenant_id = ? AND deleted_at IS NULL", Integer.class, clientId, tenantId.getValue());
        if (n == null || n == 0) throw new HandyFlowException("Client not found", HttpStatus.NOT_FOUND, "CLIENT_NOT_FOUND");
    }

    private Item itemOf(TenantId tenantId, UUID clientId, UUID itemId) {
        List<Item> r = jdbc.query("SELECT id, client_id, name, frequency, due_day, anchor_month, due_date, active FROM bk_compliance_items WHERE id = ? AND tenant_id = ? AND client_id = ?",
                (rs, n) -> new Item(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), (Integer) rs.getObject(5), (Integer) rs.getObject(6),
                        rs.getDate(7) == null ? null : rs.getDate(7).toLocalDate(), rs.getBoolean(8)), itemId, tenantId.getValue(), clientId);
        if (r.isEmpty()) throw new HandyFlowException("Deadline not found", HttpStatus.NOT_FOUND, "DEADLINE_NOT_FOUND");
        return r.get(0);
    }

    @Transactional(readOnly = true)
    public List<Item> items(TenantId tenantId, UUID clientId) {
        requireClient(tenantId, clientId);
        return jdbc.query("SELECT id, client_id, name, frequency, due_day, anchor_month, due_date, active FROM bk_compliance_items WHERE tenant_id = ? AND client_id = ? AND active ORDER BY name",
                (rs, n) -> new Item(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), (Integer) rs.getObject(5), (Integer) rs.getObject(6),
                        rs.getDate(7) == null ? null : rs.getDate(7).toLocalDate(), rs.getBoolean(8)), tenantId.getValue(), clientId);
    }

    @Transactional
    public List<Item> addItem(TenantId tenantId, UUID clientId, ItemRequest req, UUID by) {
        requireClient(tenantId, clientId);
        String problem = BkComplianceRules.itemProblem(req.name(), req.frequency(), req.dueDay(), req.anchorMonth(), req.dueDate());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID_DEADLINE");
        boolean once = "ONCE".equals(req.frequency());
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO bk_compliance_items (id, tenant_id, client_id, name, frequency, due_day, anchor_month, due_date, created_by) VALUES (?,?,?,?,?,?,?,?,?)",
                id, tenantId.getValue(), clientId, req.name().trim(), req.frequency(), once ? null : req.dueDay(),
                "MONTHLY".equals(req.frequency()) || once ? null : req.anchorMonth(), once ? Date.valueOf(req.dueDate()) : null, by);
        trail.record(tenantId, "BK_DEADLINE_ADDED", "BK_COMPLIANCE_ITEM", id, Map.of(), Map.of("clientId", String.valueOf(clientId), "name", req.name().trim(), "frequency", req.frequency()));
        return items(tenantId, clientId);
    }

    @Transactional
    public List<Item> remove(TenantId tenantId, UUID clientId, UUID itemId, UUID by) {
        itemOf(tenantId, clientId, itemId);
        jdbc.update("UPDATE bk_compliance_items SET active = false WHERE id = ? AND tenant_id = ? AND client_id = ?", itemId, tenantId.getValue(), clientId);
        trail.record(tenantId, "BK_DEADLINE_REMOVED", "BK_COMPLIANCE_ITEM", itemId, Map.of("active", true), Map.of("active", false, "by", String.valueOf(by)));
        return items(tenantId, clientId);
    }

    @Transactional
    public void markDone(TenantId tenantId, UUID clientId, UUID itemId, DoneRequest req, UUID by) {
        Item item = itemOf(tenantId, clientId, itemId);
        if (req == null || req.dueDate() == null || BkComplianceRules.occurrences(item.frequency(), item.dueDay(), item.anchorMonth(), item.dueDate(), req.dueDate(), req.dueDate()).isEmpty()) {
            throw new HandyFlowException("That is not a due date of this deadline.", HttpStatus.BAD_REQUEST, "NOT_A_DUE_DATE");
        }
        int n = jdbc.update("INSERT INTO bk_compliance_done (tenant_id, item_id, due_date, done_by, note) VALUES (?,?,?,?,?) ON CONFLICT (item_id, due_date) DO NOTHING",
                tenantId.getValue(), itemId, Date.valueOf(req.dueDate()), by, req.note() == null || req.note().isBlank() ? null : req.note().trim());
        if (n > 0) trail.record(tenantId, "BK_DEADLINE_DONE", "BK_COMPLIANCE_ITEM", itemId, Map.of(),
                Map.of("dueDate", req.dueDate().toString(), "doneBy", String.valueOf(by), "note", req.note() == null ? "" : req.note().trim()));
    }

    /**
     * Every occurrence from {@value #LOOKBACK_DAYS} days ago to {@code daysAhead} days ahead, for the clients this person may see,
     * soonest first. An item only counts from the day it was created, so adding a monthly deadline does not invent past misses.
     */
    @Transactional(readOnly = true)
    public List<Entry> calendar(TenantId tenantId, int daysAhead, LocalDate today) {
        int ahead = Math.max(1, Math.min(daysAhead, 365));
        LocalDate from = today.minusDays(LOOKBACK_DAYS), to = today.plusDays(ahead);
        record Row(UUID itemId, UUID clientId, String clientName, String name, String frequency, Integer dueDay, Integer anchorMonth, LocalDate dueDate, LocalDate created) {}
        List<Row> rows = jdbc.query("""
                SELECT i.id, i.client_id, c.trading_name, i.name, i.frequency, i.due_day, i.anchor_month, i.due_date, i.created_at::date
                  FROM bk_compliance_items i JOIN bk_clients c ON c.id = i.client_id
                 WHERE i.tenant_id = ? AND i.active AND c.deleted_at IS NULL AND c.status = 'ACTIVE'""",
                (rs, n) -> new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getString(5),
                        (Integer) rs.getObject(6), (Integer) rs.getObject(7), rs.getDate(8) == null ? null : rs.getDate(8).toLocalDate(), rs.getDate(9).toLocalDate()),
                tenantId.getValue());
        rows = access.visible(tenantId, rows, Row::clientId);
        Map<String, Instant> done = new java.util.HashMap<>();
        jdbc.query("SELECT item_id, due_date, done_at FROM bk_compliance_done WHERE tenant_id = ? AND due_date BETWEEN ? AND ?",
                rs -> { done.put(rs.getObject(1, UUID.class) + "|" + rs.getDate(2).toLocalDate(), rs.getTimestamp(3).toInstant()); },
                tenantId.getValue(), Date.valueOf(from), Date.valueOf(to));
        List<Entry> out = new ArrayList<>();
        for (Row r : rows) {
            LocalDate start = r.created().isAfter(from) ? r.created() : from;
            for (LocalDate d : BkComplianceRules.occurrences(r.frequency(), r.dueDay(), r.anchorMonth(), r.dueDate(), start, to)) {
                Instant at = done.get(r.itemId() + "|" + d);
                out.add(new Entry(r.itemId(), r.clientId(), r.clientName(), r.name(), r.frequency(), d, BkComplianceRules.state(d, today, at != null), at));
            }
        }
        out.sort(Comparator.comparing(Entry::dueDate).thenComparing(Entry::clientName));
        return out;
    }
}
