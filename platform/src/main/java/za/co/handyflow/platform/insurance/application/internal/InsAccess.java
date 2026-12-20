package za.co.handyflow.platform.insurance.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.insurance.domain.model.InsAccessRules;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * What the signed-in person may reach: which types of cover they are limited to, and which authorities they hold.
 * A system run (the nightly job) has no signed-in person and is never limited.
 */
@Component
@RequiredArgsConstructor
public class InsAccess {

    private final JdbcTemplate jdbc;

    /** SQL piece and arguments that keep only the user's types of cover. */
    public record Limit(String sql, List<Object> args) {}

    /** The types of cover this user is limited to, or an empty set for no limit. */
    public Set<String> lines(TenantId t) {
        UUID user;
        try { user = TenantContext.hasTenant() ? TenantContext.getCurrentUserId() : null; } catch (RuntimeException e) { return Set.of(); }
        if (user == null) return Set.of();
        return Set.copyOf(jdbc.queryForList("SELECT line_of_business FROM ins_user_scope WHERE tenant_id = ? AND user_id = ?", String.class, t.getValue(), user));
    }

    /** The legal entities this user is limited to, or an empty set for no limit. */
    public Set<UUID> entities(TenantId t) {
        UUID user;
        try { user = TenantContext.hasTenant() ? TenantContext.getCurrentUserId() : null; } catch (RuntimeException e) { return Set.of(); }
        if (user == null) return Set.of();
        return Set.copyOf(jdbc.queryForList("SELECT legal_entity_id FROM ins_user_entity_scope WHERE tenant_id = ? AND user_id = ?", UUID.class, t.getValue(), user));
    }

    public boolean limited(TenantId t) { return InsAccessRules.limited(lines(t)) || !entities(t).isEmpty(); }

    /** Keeps only the user's types of cover and entities. The column is a policy-style one such as "p.line_of_business". */
    public Limit limit(TenantId t, String column) {
        Set<String> scope = lines(t);
        Set<UUID> ents = entities(t);
        String alias = InsAccessRules.aliasOf(column);
        List<Object> args = new ArrayList<Object>(scope);
        String sql = InsAccessRules.limitSql(scope, column);
        if (!ents.isEmpty() && !alias.isEmpty()) {
            sql = sql + InsAccessRules.entitySql(ents, alias, "p".equals(alias));
            args.addAll(ents);
        }
        return new Limit(sql, args);
    }

    /** A policy in an entity outside the user's entities looks exactly like it does not exist. */
    public void requirePolicyEntity(TenantId t, UUID policyId) {
        Set<UUID> ents = entities(t);
        if (ents.isEmpty()) return;
        List<UUID> found = jdbc.queryForList("SELECT legal_entity_id FROM ins_policies WHERE tenant_id = ? AND id = ?", UUID.class, t.getValue(), policyId);
        if (found.isEmpty() || !InsAccessRules.allowsEntity(ents, found.get(0))) throw new ResourceNotFoundException("InsPolicy", "not found");
    }

    /** Putting something in an entity outside the user's entities is refused plainly. */
    public void requireCanUseEntity(TenantId t, UUID entityId) {
        if (!InsAccessRules.allowsEntity(entities(t), entityId)) throw new HandyFlowException("Your access is limited to some entities, and this policy would not be in one of them. Choose one of yours.", HttpStatus.FORBIDDEN, "INSURANCE_SCOPE_LIMITED");
    }

    /** Reading something outside the user's types of cover looks exactly like it does not exist. */
    public void requireLine(TenantId t, String line) {
        if (!InsAccessRules.allows(lines(t), line)) throw new ResourceNotFoundException("InsPolicy", "not found");
    }

    /** Adding something outside the user's types of cover is refused plainly. */
    public void requireCanUse(TenantId t, String line) {
        if (!InsAccessRules.allows(lines(t), line)) throw new HandyFlowException("Your access is limited to some types of cover, and this is not one of them.", HttpStatus.FORBIDDEN, "INSURANCE_SCOPE_LIMITED");
    }

    /** Figures that add up every policy are not shown to someone limited to some types of cover. */
    public void requireWholeBook(TenantId t) {
        if (limited(t)) throw new HandyFlowException("Your access is limited to some types of cover, so the figures for all cover are not shown. Use Policies, Claims and Premiums.", HttpStatus.FORBIDDEN, "INSURANCE_SCOPE_LIMITED");
    }

    /** Whether the signed-in person holds any of these authorities. */
    public boolean has(String... authorities) {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        if (a == null) return false;
        for (GrantedAuthority g : a.getAuthorities()) for (String s : authorities) if (s.equals(g.getAuthority())) return true;
        return false;
    }
}
