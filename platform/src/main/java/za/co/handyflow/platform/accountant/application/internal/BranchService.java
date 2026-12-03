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

/** Branches (offices) and which client belongs to which. Counts and members only include clients the caller may see. */
@Service("accountantBranchService")
@RequiredArgsConstructor
public class BranchService {

    public record Member(UUID clientId, String name, boolean ficaCompleted, int overdueDeadlines) {}
    public record BranchRow(UUID id, String name, String code, String city, boolean active, int clientCount, int ficaIncomplete, int overdueDeadlines, List<Member> members) {}
    public record Overview(List<BranchRow> branches, int clientsWithoutBranch) {}

    private final JdbcTemplate jdbc;
    private final ClientAccessService access;

    @Transactional(readOnly = true)
    public Overview overview(TenantId tenantId, LocalDate today) {
        UUID t = tenantId.getValue();
        Map<UUID, Integer> overdue = new HashMap<>();
        jdbc.query("SELECT client_id, COUNT(*) FROM acc_tax_deadlines WHERE tenant_id = ? AND status IN ('PENDING', 'OVERDUE') AND adjusted_due_date < ? GROUP BY client_id",
                rs -> { overdue.put(rs.getObject(1, UUID.class), rs.getInt(2)); }, t, Date.valueOf(today));
        record M(UUID clientId, UUID branchId, String name, boolean fica) {}
        List<M> all = new ArrayList<>();
        jdbc.query("SELECT id, branch_id, trading_name, fica_completed FROM acc_clients WHERE tenant_id = ? AND active AND deleted_at IS NULL ORDER BY trading_name",
                rs -> { all.add(new M(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getBoolean(4))); }, t);
        Map<UUID, List<Member>> byBranch = new HashMap<>();
        int without = 0;
        for (M m : access.visible(tenantId, all, M::clientId)) {
            if (m.branchId() == null) { without++; continue; }
            byBranch.computeIfAbsent(m.branchId(), k -> new ArrayList<>()).add(new Member(m.clientId(), m.name(), m.fica(), overdue.getOrDefault(m.clientId(), 0)));
        }
        List<BranchRow> out = new ArrayList<>();
        jdbc.query("SELECT id, name, code, city, active FROM acc_branches WHERE tenant_id = ? ORDER BY lower(name)", rs -> {
            UUID id = rs.getObject(1, UUID.class);
            List<Member> ms = byBranch.getOrDefault(id, List.of());
            out.add(new BranchRow(id, rs.getString(2), rs.getString(3), rs.getString(4), rs.getBoolean(5), ms.size(),
                    (int) ms.stream().filter(x -> !x.ficaCompleted()).count(), ms.stream().mapToInt(Member::overdueDeadlines).sum(), ms));
        }, t);
        return new Overview(out, without);
    }

    @Transactional
    public BranchRow create(TenantId tenantId, String name, String code, String city, UUID by, LocalDate today) {
        UUID t = tenantId.getValue();
        check(name, code, city, names(t, null), codes(t, null));
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO acc_branches (id, tenant_id, name, code, city, created_by) VALUES (?, ?, ?, ?, ?, ?)", id, t, name.trim(), blank(code) ? null : code.trim().toUpperCase(), blank(city) ? null : city.trim(), by);
        return one(tenantId, id, today);
    }

    @Transactional
    public BranchRow update(TenantId tenantId, UUID id, String name, String code, String city, boolean active, LocalDate today) {
        UUID t = tenantId.getValue();
        require(t, id);
        check(name, code, city, names(t, id), codes(t, id));
        jdbc.update("UPDATE acc_branches SET name = ?, code = ?, city = ?, active = ? WHERE tenant_id = ? AND id = ?",
                name.trim(), blank(code) ? null : code.trim().toUpperCase(), blank(city) ? null : city.trim(), active, t, id);
        return one(tenantId, id, today);
    }

    @Transactional
    public void delete(TenantId tenantId, UUID id) {
        UUID t = tenantId.getValue();
        require(t, id);
        Long n = jdbc.queryForObject("SELECT COUNT(*) FROM acc_clients WHERE tenant_id = ? AND branch_id = ?", Long.class, t, id);
        String problem = BranchRules.deleteProblem(n == null ? 0 : n);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "BRANCH_NOT_EMPTY");
        jdbc.update("DELETE FROM acc_branches WHERE tenant_id = ? AND id = ?", t, id);
    }

    /** Puts a client in a branch, or takes it out when {@code branchId} is null. */
    @Transactional
    public void assign(TenantId tenantId, UUID clientId, UUID branchId) {
        UUID t = tenantId.getValue();
        access.require(tenantId, clientId);
        Integer c = jdbc.queryForObject("SELECT COUNT(*) FROM acc_clients WHERE id = ? AND tenant_id = ? AND deleted_at IS NULL", Integer.class, clientId, t);
        if (c == null || c == 0) throw new ResourceNotFoundException("Client", clientId.toString());
        if (branchId != null) {
            require(t, branchId);
            Boolean active = jdbc.queryForObject("SELECT active FROM acc_branches WHERE tenant_id = ? AND id = ?", Boolean.class, t, branchId);
            String problem = BranchRules.assignProblem(Boolean.TRUE.equals(active));
            if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "BRANCH_OFF");
        }
        jdbc.update("UPDATE acc_clients SET branch_id = ? WHERE id = ? AND tenant_id = ?", branchId, clientId, t);
    }

    private BranchRow one(TenantId tenantId, UUID id, LocalDate today) {
        return overview(tenantId, today).branches().stream().filter(b -> b.id().equals(id)).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Branch", id.toString()));
    }

    private void require(UUID tenant, UUID id) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM acc_branches WHERE tenant_id = ? AND id = ?", Integer.class, tenant, id);
        if (n == null || n == 0) throw new ResourceNotFoundException("Branch", id.toString());
    }

    private List<String> names(UUID tenant, UUID except) {
        return jdbc.query("SELECT name FROM acc_branches WHERE tenant_id = ? AND (?::uuid IS NULL OR id <> ?::uuid)", (rs, i) -> rs.getString(1), tenant, except, except);
    }

    private List<String> codes(UUID tenant, UUID except) {
        return jdbc.query("SELECT code FROM acc_branches WHERE tenant_id = ? AND code IS NOT NULL AND (?::uuid IS NULL OR id <> ?::uuid)", (rs, i) -> rs.getString(1), tenant, except, except);
    }

    private static void check(String name, String code, String city, Collection<String> otherNames, Collection<String> otherCodes) {
        String p = BranchRules.nameProblem(name, otherNames);
        if (p == null) p = BranchRules.codeProblem(code, otherCodes);
        if (p == null) p = BranchRules.cityProblem(city);
        if (p != null) throw new HandyFlowException(p, HttpStatus.BAD_REQUEST, "BAD_BRANCH");
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }
}
