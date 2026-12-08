package za.co.handyflow.platform.earthmoving;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.earthmoving.domain.model.IntegrityRules;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IntegrityRulesTest {
    @Test void nothingMissingWhenAllGuardsExist() {
        assertTrue(IntegrityRules.missing(new HashSet<>(IntegrityRules.GUARDS.keySet())).isEmpty());
    }

    @Test void aMissingOverlapGuardIsNamed() {
        Set<String> present = new HashSet<>(IntegrityRules.GUARDS.keySet());
        present.remove("ex_em_hire_no_overlap");
        var missing = IntegrityRules.missing(present);
        assertEquals(1, missing.size());
        assertTrue(missing.get(0).contains("btree_gist"));
    }

    @Test void everythingIsMissingFromAnEmptyDatabase() {
        assertEquals(IntegrityRules.GUARDS.size(), IntegrityRules.missing(Set.of()).size());
    }
}
