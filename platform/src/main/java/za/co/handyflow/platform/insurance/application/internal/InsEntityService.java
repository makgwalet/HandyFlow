package za.co.handyflow.platform.insurance.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.insurance.domain.repository.InsPolicyRepository;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.*;

/**
 * Which legal entity holds a policy, and which entities a person is limited to. The entities themselves belong to the shared
 * organisation records; they are only read here (by id and name), never changed.
 */
@Service
@RequiredArgsConstructor
public class InsEntityService {

    public record EntityOption(UUID id, String name) {}
    public record PolicyEntity(UUID legalEntityId, String legalEntityName) {}

    private final JdbcTemplate jdbc;
    private final InsPolicyRepository policies;
    private final InsPolicyAudit audit;
    private final InsAccess access;

    /** Active legal entities of the tenant, by name. A limited person is offered only their own. */
    @Transactional(readOnly = true)
    public List<EntityOption> options(TenantId t) {
        Set<UUID> mine = access.entities(t);
        return jdbc.query("SELECT id, legal_name FROM legal_entities WHERE tenant_id = ? AND status = 'ACTIVE' ORDER BY legal_name LIMIT 500",
                (rs, n) -> new EntityOption(rs.getObject(1, UUID.class), rs.getString(2)), t.getValue()).stream()
                .filter(o -> mine.isEmpty() || mine.contains(o.id())).toList();
    }

    @Transactional(readOnly = true)
    public PolicyEntity of(TenantId t, UUID policyId) {
        return jdbc.query("SELECT p.legal_entity_id, e.legal_name FROM ins_policies p LEFT JOIN legal_entities e ON e.id = p.legal_entity_id AND e.tenant_id = p.tenant_id WHERE p.tenant_id = ? AND p.id = ?",
                rs -> rs.next() ? new PolicyEntity(rs.getObject(1, UUID.class), rs.getString(2)) : new PolicyEntity(null, null), t.getValue(), policyId);
    }

    private void requireEntity(TenantId t, UUID entityId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM legal_entities WHERE tenant_id = ? AND id = ?", Integer.class, t.getValue(), entityId);
        if (n == null || n == 0) throw new HandyFlowException("That entity does not exist", HttpStatus.BAD_REQUEST, "INSURANCE_ENTITY_INVALID");
    }

    /** Puts a new policy in an entity (null = none). Used by create and renew, after the policy has been saved. */
    @Transactional
    public void assign(TenantId t, UUID policyId, UUID entityId) {
        if (entityId != null) requireEntity(t, entityId);
        access.requireCanUseEntity(t, entityId);
        jdbc.update("UPDATE ins_policies SET legal_entity_id = ? WHERE tenant_id = ? AND id = ?", entityId, t.getValue(), policyId);
    }

    /** Renewal stays in the same entity. */
    @Transactional
    public void copy(TenantId t, UUID fromPolicy, UUID toPolicy) {
        jdbc.update("UPDATE ins_policies SET legal_entity_id = (SELECT legal_entity_id FROM ins_policies WHERE tenant_id = ? AND id = ?) WHERE tenant_id = ? AND id = ?", t.getValue(), fromPolicy, t.getValue(), toPolicy);
    }

    /** Moves an existing policy to another entity (or none). The person must be allowed to see both the old and the new place. */
    @Transactional
    public PolicyEntity change(TenantId t, UUID policyId, UUID entityId) {
        var policy = policies.findActiveById(t, policyId).orElseThrow(() -> new ResourceNotFoundException("InsPolicy", policyId.toString()));
        access.requireLine(t, policy.getLineOfBusiness());
        access.requirePolicyEntity(t, policyId);
        PolicyEntity before = of(t, policyId);
        assign(t, policyId, entityId);
        PolicyEntity after = of(t, policyId);
        audit.record(policy, "ENTITY_CHANGED", "Entity changed from " + label(before) + " to " + label(after), before.legalEntityId() == null ? null : before.legalEntityId().toString(), entityId == null ? null : entityId.toString());
        return after;
    }

    private static String label(PolicyEntity e) { return e.legalEntityName() == null ? "none" : e.legalEntityName(); }

    /** The entities each active person is limited to. */
    @Transactional(readOnly = true)
    public Map<UUID, List<UUID>> scopes(TenantId t) {
        Map<UUID, List<UUID>> out = new HashMap<>();
        jdbc.query("SELECT user_id, legal_entity_id FROM ins_user_entity_scope WHERE tenant_id = ?", rs -> { out.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>()).add(rs.getObject(2, UUID.class)); }, t.getValue());
        return out;
    }

    @Transactional
    public List<UUID> setScope(TenantId t, UUID userId, List<UUID> entityIds) {
        Integer exists = jdbc.queryForObject("SELECT count(*) FROM users WHERE tenant_id = ? AND id = ?", Integer.class, t.getValue(), userId);
        if (exists == null || exists == 0) throw new ResourceNotFoundException("User", userId.toString());
        Set<UUID> ids = entityIds == null ? Set.of() : new LinkedHashSet<>(entityIds);
        for (UUID id : ids) requireEntity(t, id);
        jdbc.update("DELETE FROM ins_user_entity_scope WHERE tenant_id = ? AND user_id = ?", t.getValue(), userId);
        for (UUID id : ids) jdbc.update("INSERT INTO ins_user_entity_scope (tenant_id, user_id, legal_entity_id) VALUES (?,?,?)", t.getValue(), userId, id);
        return List.copyOf(ids);
    }
}
