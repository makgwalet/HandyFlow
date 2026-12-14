package za.co.handyflow.platform.contracting.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.contracting.domain.model.ConfidentialityRules;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Record-level access for confidential contracts. Plain SQL on purpose: the check runs in front of every contract route, so it
 * reads two small tables and nothing else. A contract that does not exist, or is in another tenant, is "not confidential" here;
 * the route's own lookup then answers 404.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ContractConfidentiality {

    public static final String OVERRIDE = "CONTRACTS_CONFIDENTIAL";

    private final JdbcTemplate jdbc;

    /** True when the signed-in person holds the permission that opens every confidential contract. */
    public static boolean holdsOverride() {
        var a = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        return a != null && a.getAuthorities().stream().anyMatch(g -> OVERRIDE.equals(g.getAuthority()));
    }

    public record State(boolean confidential, UUID creator, List<UUID> named) {}

    @Transactional(readOnly = true)
    public Optional<State> state(TenantId tenantId, UUID contractId) {
        List<Object[]> row = jdbc.query("SELECT confidential, created_by FROM contracts WHERE id = ? AND tenant_id = ? AND deleted_at IS NULL",
                (rs, i) -> new Object[]{rs.getBoolean(1), rs.getObject(2, UUID.class)}, contractId, tenantId.getValue());
        if (row.isEmpty()) return Optional.empty();
        boolean confidential = (Boolean) row.get(0)[0];
        List<UUID> named = confidential
                ? jdbc.query("SELECT user_id FROM contract_access WHERE contract_id = ? AND tenant_id = ?", (rs, i) -> rs.getObject(1, UUID.class), contractId, tenantId.getValue())
                : List.of();
        return Optional.of(new State(confidential, (UUID) row.get(0)[1], named));
    }

    /** True when this user may open the contract (or it does not exist: the route answers that itself). */
    @Transactional(readOnly = true)
    public boolean canOpen(TenantId tenantId, UUID contractId, UUID userId, boolean holdsOverride) {
        return state(tenantId, contractId).map(s -> ConfidentialityRules.canOpen(s.confidential(), s.creator(), userId, s.named(), holdsOverride)).orElse(true);
    }

    @Transactional
    public State change(TenantId tenantId, UUID contractId, UUID actor, boolean holdsOverride, boolean confidential, List<UUID> named) {
        State now = state(tenantId, contractId).orElseThrow(() -> new HandyFlowException("Contract not found", org.springframework.http.HttpStatus.NOT_FOUND, "NOT_FOUND"));
        if (!ConfidentialityRules.canOpen(now.confidential(), now.creator(), actor, now.named(), holdsOverride))
            throw new HandyFlowException("Contract not found", org.springframework.http.HttpStatus.NOT_FOUND, "NOT_FOUND");
        if (!ConfidentialityRules.canChange(now.creator(), actor, holdsOverride))
            throw new HandyFlowException("Only the person who made this contract, or someone who looks after confidential contracts, can change this",
                    org.springframework.http.HttpStatus.FORBIDDEN, "FORBIDDEN");
        Set<UUID> people = new LinkedHashSet<>(named == null ? List.of() : named);
        people.remove(now.creator());
        jdbc.update("UPDATE contracts SET confidential = ? WHERE id = ? AND tenant_id = ?", confidential, contractId, tenantId.getValue());
        jdbc.update("DELETE FROM contract_access WHERE contract_id = ? AND tenant_id = ?", contractId, tenantId.getValue());
        if (confidential) {
            for (UUID u : people) {
                int ok = jdbc.update("INSERT INTO contract_access (contract_id, tenant_id, user_id, granted_by) "
                        + "SELECT ?, ?, u.id, ? FROM users u WHERE u.id = ? AND u.tenant_id = ?", contractId, tenantId.getValue(), actor, u, tenantId.getValue());
                if (ok == 0) throw new HandyFlowException("One of the people you named is not a user of this organisation",
                        org.springframework.http.HttpStatus.BAD_REQUEST, "UNKNOWN_USER");
            }
        }
        log.info("Contract {} confidentiality set to {} by {} ({} named)", contractId, confidential, actor, confidential ? people.size() : 0);
        return state(tenantId, contractId).orElseThrow();
    }

    /** {@link #hiddenFrom} for the signed-in person, never empty (the queries need at least one value to compare with). */
    @Transactional(readOnly = true)
    public List<UUID> hiddenForQuery(TenantId tenantId) {
        List<UUID> hidden = hiddenFrom(tenantId, za.co.handyflow.platform.shared.TenantContext.getCurrentUserId(), holdsOverride());
        return hidden.isEmpty() ? List.of(new UUID(0, 0)) : hidden;
    }

    /** The contract an obligation belongs to, or empty. */
    @Transactional(readOnly = true)
    public Optional<UUID> contractOfObligation(TenantId tenantId, UUID obligationId) {
        return jdbc.query("SELECT contract_id FROM contract_obligations WHERE id = ? AND tenant_id = ?", (rs, i) -> rs.getObject(1, UUID.class),
                obligationId, tenantId.getValue()).stream().findFirst();
    }

    /** Ids of the confidential contracts this user may not open: used to keep them out of lists. */
    @Transactional(readOnly = true)
    public List<UUID> hiddenFrom(TenantId tenantId, UUID userId, boolean holdsOverride) {
        if (holdsOverride) return List.of();
        return jdbc.query("SELECT c.id FROM contracts c WHERE c.tenant_id = ? AND c.confidential AND c.deleted_at IS NULL "
                + "AND (c.created_by IS NULL OR c.created_by <> ?) "
                + "AND NOT EXISTS (SELECT 1 FROM contract_access a WHERE a.contract_id = c.id AND a.user_id = ?)",
                (rs, i) -> rs.getObject(1, UUID.class), tenantId.getValue(), userId, userId);
    }
}
