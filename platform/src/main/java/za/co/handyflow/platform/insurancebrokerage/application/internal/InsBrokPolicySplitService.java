package za.co.handyflow.platform.insurancebrokerage.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokRules;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokRules.Split;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokRules.SplitVersion;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Sharing a policy's commission between advisers. A split only changes who the income report credits in its "by adviser" view: nothing is posted,
 * nobody is paid, no invoice changes. A policy with no split is credited to its client's adviser. A split starts on a date (0932): each income line uses the split in force on its
 * own date, so changing it from a date does not restate earlier months. Changing it from an earlier date does restate from that date; the change history records the date.
 */
@Service
@RequiredArgsConstructor
public class InsBrokPolicySplitService {

    private final JdbcTemplate jdbc;
    private final InsBrokAccessService access;
    private final InsBrokHistoryService history;

    public record Line(UUID adviserUserId, String adviserName, int percent) {}
    /** One version of a policy's split: the lines in force from a date (no lines: not split from then). */
    public record Version(LocalDate from, List<Line> lines) {}

    /** The split in force today on one policy (empty when none). Limited to policies of clients the caller may see. */
    @Transactional(readOnly = true)
    public List<Line> get(TenantId tenantId, UUID policyId) {
        LocalDate today = LocalDate.now();
        List<Line> current = List.of();
        LocalDate best = null;
        for (Version v : versions(tenantId, policyId)) {
            if (v.from().isAfter(today) || (best != null && !v.from().isAfter(best))) continue;
            best = v.from(); current = v.lines();
        }
        return current;
    }

    /** Every version of one policy's split, oldest first, with names. */
    @Transactional(readOnly = true)
    public List<Version> versions(TenantId tenantId, UUID policyId) {
        requirePolicy(tenantId, policyId);
        java.util.Map<LocalDate, List<Line>> byDate = new java.util.TreeMap<>();
        jdbc.query("SELECT s.effective_from, s.adviser_user_id, s.percent, TRIM(CONCAT(u.first_name, ' ', u.last_name)) AS name FROM insbrok_policy_splits s "
                        + "LEFT JOIN users u ON u.id = s.adviser_user_id AND u.tenant_id = s.tenant_id WHERE s.tenant_id = ? AND s.policy_id = ? ORDER BY s.effective_from, s.percent DESC NULLS LAST, s.created_at",
                rs -> {
                    List<Line> l = byDate.computeIfAbsent(rs.getObject("effective_from", LocalDate.class), k -> new ArrayList<>());
                    if (rs.getObject("adviser_user_id") != null) l.add(new Line((UUID) rs.getObject("adviser_user_id"), rs.getString("name"), rs.getInt("percent")));
                }, tenantId.getValue(), policyId);
        List<Version> out = new ArrayList<>();
        byDate.forEach((d, l) -> out.add(new Version(d, l)));
        return out;
    }

    /**
     * Sets the split from a date: replaces the version that starts on exactly that date, and leaves every other version alone. An empty list means "not split
     * from this date". Every adviser must be a user of this company.
     */
    @Transactional
    public List<Line> set(TenantId tenantId, UUID policyId, LocalDate from, List<Split> shares) {
        requirePolicy(tenantId, policyId);
        String dateProblem = InsBrokRules.splitDateProblem(from);
        if (dateProblem != null) throw new IllegalArgumentException(dateProblem);
        List<Split> wanted = shares == null ? List.of() : shares;
        String problem = InsBrokRules.splitProblem(wanted);
        if (problem != null) throw new IllegalArgumentException(problem);
        for (Split s : wanted) {
            Integer n = jdbc.queryForObject("SELECT count(*) FROM users WHERE id = ? AND tenant_id = ?", Integer.class, s.adviserUserId(), tenantId.getValue());
            if (n == null || n == 0) throw new IllegalArgumentException("Every adviser must be a user of this company.");
        }
        UUID by = InsBrokAccessService.currentUser();
        jdbc.update("DELETE FROM insbrok_policy_splits WHERE tenant_id = ? AND policy_id = ? AND effective_from = ?", tenantId.getValue(), policyId, java.sql.Date.valueOf(from));
        if (wanted.isEmpty()) {
            jdbc.update("INSERT INTO insbrok_policy_splits (id, tenant_id, policy_id, adviser_user_id, percent, effective_from, created_by) VALUES (?, ?, ?, NULL, NULL, ?, ?)",
                    UUID.randomUUID(), tenantId.getValue(), policyId, java.sql.Date.valueOf(from), by);
        }
        for (Split s : wanted) {
            jdbc.update("INSERT INTO insbrok_policy_splits (id, tenant_id, policy_id, adviser_user_id, percent, effective_from, created_by) VALUES (?, ?, ?, ?, ?, ?, ?)",
                    UUID.randomUUID(), tenantId.getValue(), policyId, s.adviserUserId(), s.percent(), java.sql.Date.valueOf(from), by);
        }
        history.record(tenantId, "POLICY", policyId, "SPLIT_CHANGED", (wanted.isEmpty() ? "Adviser split ended"
                : "Adviser split set: " + wanted.stream().map(s -> String.valueOf(s.percent())).collect(java.util.stream.Collectors.joining("/")) + " between " + wanted.size() + " advisers") + " from " + from);
        return get(tenantId, policyId);
    }

    /** Takes away the version that starts on a date (to undo a mistake). The versions before it then apply again. */
    @Transactional
    public List<Version> remove(TenantId tenantId, UUID policyId, LocalDate from) {
        requirePolicy(tenantId, policyId);
        String dateProblem = InsBrokRules.splitDateProblem(from);
        if (dateProblem != null) throw new IllegalArgumentException(dateProblem);
        int n = jdbc.update("DELETE FROM insbrok_policy_splits WHERE tenant_id = ? AND policy_id = ? AND effective_from = ?", tenantId.getValue(), policyId, java.sql.Date.valueOf(from));
        if (n == 0) throw new ResourceNotFoundException("InsBrokPolicySplit", from.toString());
        history.record(tenantId, "POLICY", policyId, "SPLIT_CHANGED", "Adviser split starting " + from + " removed");
        return versions(tenantId, policyId);
    }

    /** A renewal term keeps its predecessor's split versions, so renewing does not quietly move the income to the client's adviser. */
    @Transactional
    public void copy(TenantId tenantId, UUID fromPolicyId, UUID toPolicyId) {
        jdbc.update("INSERT INTO insbrok_policy_splits (id, tenant_id, policy_id, adviser_user_id, percent, effective_from, created_by) "
                        + "SELECT gen_random_uuid(), tenant_id, ?, adviser_user_id, percent, effective_from, created_by FROM insbrok_policy_splits WHERE tenant_id = ? AND policy_id = ?",
                toPolicyId, tenantId.getValue(), fromPolicyId);
    }

    /** Every split version in this company, by policy, for the income report and the adviser statement. */
    @Transactional(readOnly = true)
    public Map<UUID, List<SplitVersion>> allByPolicy(TenantId tenantId) {
        Map<UUID, Map<LocalDate, List<Split>>> raw = new HashMap<>();
        jdbc.query("SELECT policy_id, effective_from, adviser_user_id, percent FROM insbrok_policy_splits WHERE tenant_id = ? ORDER BY created_at, id",
                rs -> {
                    List<Split> l = raw.computeIfAbsent((UUID) rs.getObject("policy_id"), k -> new HashMap<>()).computeIfAbsent(rs.getObject("effective_from", LocalDate.class), k -> new ArrayList<>());
                    if (rs.getObject("adviser_user_id") != null) l.add(new Split((UUID) rs.getObject("adviser_user_id"), rs.getInt("percent")));
                }, tenantId.getValue());
        Map<UUID, List<SplitVersion>> m = new HashMap<>();
        raw.forEach((p, byDate) -> { List<SplitVersion> vs = new ArrayList<>(); byDate.forEach((d, l) -> vs.add(new SplitVersion(d, l))); m.put(p, vs); });
        return m;
    }

    private void requirePolicy(TenantId tenantId, UUID policyId) {
        List<UUID> clients = jdbc.queryForList("SELECT client_id FROM insbrok_policies WHERE tenant_id = ? AND id = ?", UUID.class, tenantId.getValue(), policyId);
        if (clients.isEmpty()) throw new ResourceNotFoundException("InsBrokPolicy", String.valueOf(policyId));
        access.requireClient(tenantId, clients.get(0));
    }
}
