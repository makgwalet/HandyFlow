package za.co.handyflow.platform.insurance.domain.model;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class InsEntityRulesTest {
    private static final UUID A = UUID.randomUUID(), B = UUID.randomUUID();
    @Test void noLimitAllowsEverything() {
        assertTrue(InsAccessRules.allowsEntity(List.of(), null));
        assertTrue(InsAccessRules.allowsEntity(null, A));
        assertEquals(" ", InsAccessRules.entitySql(List.of(), "p", true));
    }
    @Test void limitedAllowsOnlyOwnAndNeverNone() {
        assertTrue(InsAccessRules.allowsEntity(List.of(A), A));
        assertFalse(InsAccessRules.allowsEntity(List.of(A), B));
        assertFalse(InsAccessRules.allowsEntity(List.of(A), null));
    }
    @Test void sqlDirectAndViaPolicy() {
        assertEquals(" AND p.legal_entity_id IN (?,?) ", InsAccessRules.entitySql(List.of(A, B), "p", true));
        assertEquals(" AND a.policy_id IN (SELECT x.id FROM ins_policies x WHERE x.tenant_id = a.tenant_id AND x.legal_entity_id IN (?)) ", InsAccessRules.entitySql(List.of(A), "a", false));
    }
    @Test void alias() {
        assertEquals("p", InsAccessRules.aliasOf("p.line_of_business"));
        assertEquals("", InsAccessRules.aliasOf("line_of_business"));
        assertEquals("", InsAccessRules.aliasOf(null));
    }
}
