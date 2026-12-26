package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Branches, who is limited to which, and which branch a quote or invoice belongs to. */
@Service("invoicingBranchService")
@RequiredArgsConstructor
public class BranchService {

    private final JdbcTemplate jdbc;

    /** Optional so a hand-built service still works; in the application it is always there. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.shared.ScopeFilter scopes;

    public record Branch(UUID id, String code, String name, boolean active, List<UUID> userIds) {}

    public record Picked(UUID id, String code) {}

    @Transactional(readOnly = true)
    public List<Branch> list(TenantId tenantId) {
        List<Branch> out = new ArrayList<>();
        jdbc.query("SELECT id, code, name, active FROM inv_branch WHERE tenant_id = ? ORDER BY code", rs -> {
            UUID id = rs.getObject("id", UUID.class);
            out.add(new Branch(id, rs.getString("code"), rs.getString("name"), rs.getBoolean("active"),
                    jdbc.queryForList("SELECT user_id FROM inv_branch_user WHERE tenant_id = ? AND branch_id = ?", UUID.class, tenantId.getValue(), id)));
        }, tenantId.getValue());
        return out;
    }

    @Transactional
    public Branch create(TenantId tenantId, String code, String name) {
        String c = BranchRules.cleanCode(code);
        String problem = BranchRules.codeProblem(c);
        if (problem == null) problem = BranchRules.nameProblem(name);
        if (problem != null) throw new IllegalArgumentException(problem);
        Integer same = jdbc.queryForObject("SELECT COUNT(*) FROM inv_branch WHERE tenant_id = ? AND code = ?", Integer.class, tenantId.getValue(), c);
        if (same != null && same > 0) throw new IllegalArgumentException("There is already a branch with the code " + c + ".");
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO inv_branch (id, tenant_id, code, name) VALUES (?, ?, ?, ?)", id, tenantId.getValue(), c, name.trim());
        return new Branch(id, c, name.trim(), true, List.of());
    }

    /** The code cannot change once documents carry it; the name and whether it is in use can. */
    @Transactional
    public void update(TenantId tenantId, UUID id, String name, boolean active) {
        String problem = BranchRules.nameProblem(name);
        if (problem != null) throw new IllegalArgumentException(problem);
        int n = jdbc.update("UPDATE inv_branch SET name = ?, active = ? WHERE id = ? AND tenant_id = ?", name.trim(), active, id, tenantId.getValue());
        if (n == 0) throw new ResourceNotFoundException("Branch", id.toString());
    }

    @Transactional
    public void setUsers(TenantId tenantId, UUID id, List<UUID> userIds) {
        Integer exists = jdbc.queryForObject("SELECT COUNT(*) FROM inv_branch WHERE id = ? AND tenant_id = ?", Integer.class, id, tenantId.getValue());
        if (exists == null || exists == 0) throw new ResourceNotFoundException("Branch", id.toString());
        jdbc.update("DELETE FROM inv_branch_user WHERE tenant_id = ? AND branch_id = ?", tenantId.getValue(), id);
        if (userIds != null) for (UUID u : new java.util.LinkedHashSet<>(userIds))
            jdbc.update("INSERT INTO inv_branch_user (tenant_id, branch_id, user_id) VALUES (?, ?, ?)", tenantId.getValue(), id, u);
    }

    /**
     * The branches a person is limited to, by the list of the branch and by the places their roles are for; they have to pass both. Empty means they are not limited (also
     * when there is no person, such as a scheduler). Limited to nothing is one ID that no branch has.
     */
    @Transactional(readOnly = true)
    public List<UUID> allowedBranchIds(TenantId tenantId, UUID userId) {
        if (userId == null) return List.of();
        List<UUID> own = jdbc.queryForList("SELECT branch_id FROM inv_branch_user WHERE tenant_id = ? AND user_id = ?", UUID.class, tenantId.getValue(), userId);
        if (scopes == null) return own;
        return List.copyOf(za.co.handyflow.platform.shared.ScopeFilter.both(java.util.Set.copyOf(own), scopes.records(tenantId, userId, "invoicing", za.co.handyflow.platform.shared.ScopeFilter.Source.INVOICE_BRANCH)));
    }

    /**
     * The branch a new document goes in, or null for the company's main series. A person limited to one branch gets it without picking;
     * limited to several, they must pick one.
     */
    @Transactional(readOnly = true)
    public Picked resolveForCreate(TenantId tenantId, UUID userId, UUID branchId) {
        List<UUID> allowed = allowedBranchIds(tenantId, userId);
        UUID id = branchId;
        if (id == null && allowed.size() == 1) id = allowed.get(0);
        if (id == null && !allowed.isEmpty()) throw new IllegalArgumentException("Choose a branch for this document.");
        if (id == null) return null;
        var rows = jdbc.queryForList("SELECT code, active FROM inv_branch WHERE id = ? AND tenant_id = ?", id, tenantId.getValue());
        String problem = BranchRules.pickProblem(allowed, !rows.isEmpty(), !rows.isEmpty() && Boolean.TRUE.equals(rows.get(0).get("active")), id);
        if (problem != null) throw new IllegalArgumentException(problem);
        return new Picked(id, (String) rows.get(0).get("code"));
    }

    @Transactional(readOnly = true)
    public UUID branchOf(String table, UUID documentId, TenantId tenantId) {
        var rows = jdbc.queryForList("SELECT branch_id FROM " + safe(table) + " WHERE id = ? AND tenant_id = ?", documentId, tenantId.getValue());
        return rows.isEmpty() ? null : (UUID) rows.get(0).get("branch_id");
    }

    @Transactional(readOnly = true)
    public String codeOf(TenantId tenantId, UUID branchId) {
        if (branchId == null) return null;
        var rows = jdbc.queryForList("SELECT code FROM inv_branch WHERE id = ? AND tenant_id = ?", String.class, branchId, tenantId.getValue());
        return rows.isEmpty() ? null : rows.get(0);
    }

    @Transactional
    public void stamp(String table, UUID documentId, TenantId tenantId, UUID branchId) {
        jdbc.update("UPDATE " + safe(table) + " SET branch_id = ? WHERE id = ? AND tenant_id = ?", branchId, documentId, tenantId.getValue());
    }

    /** Refuses (as not found) a document that belongs to a branch the person is not assigned to. */
    @Transactional(readOnly = true)
    public void requireAccess(TenantId tenantId, UUID userId, String table, UUID documentId, String what) {
        List<UUID> allowed = allowedBranchIds(tenantId, userId);
        if (allowed.isEmpty()) return;
        if (!BranchRules.mayUse(allowed, branchOf(table, documentId, tenantId))) throw new ResourceNotFoundException(what, documentId.toString());
    }

    private static String safe(String table) {
        if (!"invoices".equals(table) && !"quotes".equals(table)) throw new IllegalArgumentException("Unknown table");
        return table;
    }
}
