package za.co.handyflow.platform.accountant.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.sql.Date;
import java.time.LocalDate;
import java.util.*;

/** Client groups: related entities kept together. Members are limited to the clients the caller may see. */
@Service
@RequiredArgsConstructor
public class ClientGroupService {

    public record Member(UUID clientId, String name, boolean ficaCompleted, int overdueDeadlines) {}
    public record GroupRow(UUID id, String name, String notes, int memberCount, int ficaIncomplete, int overdueDeadlines, List<Member> members) {}

    private final JdbcTemplate jdbc;
    private final ClientAccessService access;

    @Transactional(readOnly = true)
    public List<GroupRow> list(TenantId tenantId, LocalDate today) {
        UUID t = tenantId.getValue();
        Map<UUID, int[]> overdue = new HashMap<>();
        jdbc.query("SELECT client_id, COUNT(*) FROM acc_tax_deadlines WHERE tenant_id = ? AND status IN ('PENDING', 'OVERDUE') AND adjusted_due_date < ? GROUP BY client_id",
                rs -> { overdue.put(rs.getObject(1, UUID.class), new int[]{rs.getInt(2)}); }, t, Date.valueOf(today));
        record M(UUID clientId, UUID groupId, String name, boolean fica) {}
        List<M> all = new ArrayList<>();
        jdbc.query("SELECT id, group_id, trading_name, fica_completed FROM acc_clients WHERE tenant_id = ? AND group_id IS NOT NULL AND active AND deleted_at IS NULL ORDER BY trading_name",
                rs -> { all.add(new M(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getBoolean(4))); }, t);
        Map<UUID, List<Member>> byGroup = new HashMap<>();
        for (M m : access.visible(tenantId, all, M::clientId))
            byGroup.computeIfAbsent(m.groupId(), k -> new ArrayList<>())
                    .add(new Member(m.clientId(), m.name(), m.fica(), overdue.getOrDefault(m.clientId(), new int[]{0})[0]));
        List<GroupRow> out = new ArrayList<>();
        jdbc.query("SELECT id, name, notes FROM acc_client_groups WHERE tenant_id = ? ORDER BY lower(name)", rs -> {
            UUID id = rs.getObject(1, UUID.class);
            List<Member> ms = byGroup.getOrDefault(id, List.of());
            out.add(new GroupRow(id, rs.getString(2), rs.getString(3), ms.size(),
                    (int) ms.stream().filter(x -> !x.ficaCompleted()).count(),
                    ms.stream().mapToInt(Member::overdueDeadlines).sum(), ms));
        }, t);
        return out;
    }

    @Transactional
    public GroupRow create(TenantId tenantId, String name, String notes, UUID by, LocalDate today) {
        UUID t = tenantId.getValue();
        check(name, notes, otherNames(t, null));
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO acc_client_groups (id, tenant_id, name, notes, created_by) VALUES (?, ?, ?, ?, ?)", id, t, name.trim(), blankToNull(notes), by);
        return one(tenantId, id, today);
    }

    @Transactional
    public GroupRow update(TenantId tenantId, UUID id, String name, String notes, LocalDate today) {
        UUID t = tenantId.getValue();
        require(t, id);
        check(name, notes, otherNames(t, id));
        jdbc.update("UPDATE acc_client_groups SET name = ?, notes = ? WHERE tenant_id = ? AND id = ?", name.trim(), blankToNull(notes), t, id);
        return one(tenantId, id, today);
    }

    @Transactional
    public void delete(TenantId tenantId, UUID id) {
        UUID t = tenantId.getValue();
        require(t, id);
        Long members = jdbc.queryForObject("SELECT COUNT(*) FROM acc_clients WHERE tenant_id = ? AND group_id = ?", Long.class, t, id);
        String problem = ClientGroupRules.deleteProblem(members == null ? 0 : members);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "GROUP_NOT_EMPTY");
        jdbc.update("DELETE FROM acc_client_groups WHERE tenant_id = ? AND id = ?", t, id);
    }

    /** Puts a client in a group, or takes it out when {@code groupId} is null. */
    @Transactional
    public void assign(TenantId tenantId, UUID clientId, UUID groupId) {
        UUID t = tenantId.getValue();
        access.require(tenantId, clientId);
        Integer c = jdbc.queryForObject("SELECT COUNT(*) FROM acc_clients WHERE id = ? AND tenant_id = ? AND deleted_at IS NULL", Integer.class, clientId, t);
        if (c == null || c == 0) throw new ResourceNotFoundException("Client", clientId.toString());
        if (groupId != null) require(t, groupId);
        jdbc.update("UPDATE acc_clients SET group_id = ? WHERE id = ? AND tenant_id = ?", groupId, clientId, t);
    }

    private GroupRow one(TenantId tenantId, UUID id, LocalDate today) {
        return list(tenantId, today).stream().filter(g -> g.id().equals(id)).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Client group", id.toString()));
    }

    private void require(UUID tenant, UUID id) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM acc_client_groups WHERE tenant_id = ? AND id = ?", Integer.class, tenant, id);
        if (n == null || n == 0) throw new ResourceNotFoundException("Client group", id.toString());
    }

    private List<String> otherNames(UUID tenant, UUID except) {
        return jdbc.query("SELECT name FROM acc_client_groups WHERE tenant_id = ? AND (?::uuid IS NULL OR id <> ?::uuid)",
                (rs, i) -> rs.getString(1), tenant, except, except);
    }

    private static void check(String name, String notes, Collection<String> others) {
        String p = ClientGroupRules.nameProblem(name, others);
        if (p == null) p = ClientGroupRules.notesProblem(notes);
        if (p != null) throw new HandyFlowException(p, HttpStatus.BAD_REQUEST, "BAD_GROUP");
    }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
