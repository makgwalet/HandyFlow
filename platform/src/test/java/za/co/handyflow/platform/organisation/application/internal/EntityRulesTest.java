package za.co.handyflow.platform.organisation.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class EntityRulesTest {
    private static final LocalDate D = LocalDate.of(2026, 1, 1);

    @Test void countryIsUpperCasedAndValidated() {
        assertEquals("ZA", EntityRules.country(" za "));
        assertNull(EntityRules.country(" "));
        assertNull(EntityRules.country(null));
        assertThrows(IllegalArgumentException.class, () -> EntityRules.country("ZAF"));
        assertThrows(IllegalArgumentException.class, () -> EntityRules.country("1A"));
    }

    @Test void registrationNumberKeptAsTypedAndBlankIsNull() {
        assertEquals("2019/123456/07", EntityRules.registrationNumber(" 2019/123456/07 "));
        assertNull(EntityRules.registrationNumber("  "));
    }

    @Test void aValidEntityHasNoProblems() {
        assertTrue(EntityRules.validateEntity("Acme (Pty) Ltd", "COMPANY", "ZA", "2019/123456/07", D, D, null,
                List.of(new EntityRules.TaxRef("ZA", "VAT", "4123456789"))).isEmpty());
    }

    @Test void nothingAssumesASouthAfricanNumber() {
        assertTrue(EntityRules.validateEntity("Acme Ltd", "COMPANY", "GB", "01234567", null, null, null, List.of()).isEmpty());
        assertTrue(EntityRules.validateEntity("Acme Kenya", "BRANCH", "KE", "PVT-ABC123", null, null, null, List.of()).isEmpty());
    }

    @Test void problemsAreReportedTogether() {
        List<String> p = EntityRules.validateEntity(" ", "CLUB", "ZAF", null, D, D.minusDays(1), D.minusDays(5), List.of(new EntityRules.TaxRef(null, "", " ")));
        assertTrue(p.size() >= 6, p.toString());
    }

    @Test void aRegistrationNumberNeedsItsCountry() {
        assertTrue(EntityRules.validateEntity("Acme", "COMPANY", null, "123", null, null, null, List.of()).stream().anyMatch(s -> s.contains("country")));
    }

    @Test void statusMoves() {
        assertTrue(EntityRules.statusMoveAllowed("ACTIVE", "DORMANT"));
        assertTrue(EntityRules.statusMoveAllowed("DORMANT", "ACTIVE"));
        assertTrue(EntityRules.statusMoveAllowed("ACTIVE", "SOLD"));
        assertTrue(EntityRules.statusMoveAllowed("DORMANT", "DISSOLVED"));
        assertFalse(EntityRules.statusMoveAllowed("DISSOLVED", "ACTIVE"));
        assertFalse(EntityRules.statusMoveAllowed("SOLD", "DORMANT"));
        assertFalse(EntityRules.statusMoveAllowed("ACTIVE", "ACTIVE"));
        assertFalse(EntityRules.statusMoveAllowed("ACTIVE", "GONE"));
    }

    @Test void parentLoopsAreCaught() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID(), c = UUID.randomUUID();
        Map<UUID, UUID> parentOf = Map.of(b, a, c, b); // a <- b <- c
        assertTrue(EntityRules.wouldLoop(a, c, parentOf));   // making a a child of c closes the loop
        assertTrue(EntityRules.wouldLoop(a, a, parentOf));
        assertFalse(EntityRules.wouldLoop(c, a, parentOf));
        assertFalse(EntityRules.wouldLoop(a, null, parentOf));
    }

    @Test void relationshipRules() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        assertTrue(EntityRules.validateRelationship("SUBSIDIARY_OF", a, b, new BigDecimal("75.5"), D, null).isEmpty());
        assertFalse(EntityRules.validateRelationship("SUBSIDIARY_OF", a, a, null, null, null).isEmpty());
        assertFalse(EntityRules.validateRelationship("SUBSIDIARY_OF", a, b, new BigDecimal("101"), null, null).isEmpty());
        assertFalse(EntityRules.validateRelationship("SUBSIDIARY_OF", a, b, new BigDecimal("-1"), null, null).isEmpty());
        assertFalse(EntityRules.validateRelationship("MARRIED_TO", a, b, null, null, null).isEmpty());
        assertFalse(EntityRules.validateRelationship("OTHER", a, b, null, D, D.minusDays(1)).isEmpty());
    }

    @Test void effectiveDates() {
        assertTrue(EntityRules.activeOn(null, null, D));
        assertTrue(EntityRules.activeOn(D, D, D));
        assertFalse(EntityRules.activeOn(D.plusDays(1), null, D));
        assertFalse(EntityRules.activeOn(null, D.minusDays(1), D));
    }

    @Test void anAssignmentCoversItsLevelAndBeneathNeverAboveOrBeside() {
        UUID org = UUID.randomUUID(), ent = UUID.randomUUID(), unit = UUID.randomUUID(), otherEnt = UUID.randomUUID(), otherOrg = UUID.randomUUID();
        // organisation-level assignment covers everything in that organisation
        assertTrue(EntityRules.covers("ORGANISATION", org, org, ent, unit));
        assertTrue(EntityRules.covers("ORGANISATION", org, org, otherEnt, null));
        assertFalse(EntityRules.covers("ORGANISATION", org, otherOrg, ent, unit));
        // entity-level covers the entity and its units, not a sibling entity and not the organisation itself
        assertTrue(EntityRules.covers("LEGAL_ENTITY", ent, org, ent, unit));
        assertTrue(EntityRules.covers("LEGAL_ENTITY", ent, org, ent, null));
        assertFalse(EntityRules.covers("LEGAL_ENTITY", ent, org, otherEnt, null));
        assertFalse(EntityRules.covers("LEGAL_ENTITY", ent, org, null, null));
        // unit-level covers only that unit
        assertTrue(EntityRules.covers("BUSINESS_UNIT", unit, org, ent, unit));
        assertFalse(EntityRules.covers("BUSINESS_UNIT", unit, org, ent, null));
        assertFalse(EntityRules.covers("BUSINESS_UNIT", unit, org, ent, UUID.randomUUID()));
        // nothing assigned, nothing covered
        assertFalse(EntityRules.covers(null, null, org, ent, unit));
        assertFalse(EntityRules.covers("TENANT", org, org, ent, unit));
    }
}
