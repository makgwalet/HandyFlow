package za.co.handyflow.platform.internalaudit.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.internalaudit.application.internal.AuditAiRules.*;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AuditAiRulesTest {
    @Test
    void offMeansOffWhateverElseIsTrue() {
        assertEquals(Outcome.REFUSED_OFF, AuditAiRules.decide(false, true, true));
    }

    @Test
    void anEngagementMustBeNamedAndOpenableByThePerson() {
        assertEquals(Outcome.REFUSED_NO_ENGAGEMENT, AuditAiRules.decide(true, false, true));
        assertEquals(Outcome.REFUSED_NO_ACCESS, AuditAiRules.decide(true, true, false));
        assertEquals(Outcome.ALLOWED, AuditAiRules.decide(true, true, true));
    }

    @Test
    void everyOutcomeHasWords() {
        for (Outcome o : Outcome.values()) assertFalse(AuditAiRules.message(o).isBlank());
    }

    @Test
    void aiIsReadOnlyAndHasNoFeatureYet() {
        assertTrue(AuditAiRules.READ_ONLY);
        assertTrue(AuditAiRules.FEATURES.isEmpty());
    }

    private Facts facts(boolean perms, int auditPerms, boolean eng, int files, int served, int fallbacks, long a, long t) {
        return new Facts(perms, auditPerms, eng, false, files, served, fallbacks, a, t);
    }

    @Test
    void readinessIsMetOnlyWhenAllFourAre() {
        List<Check> all = AuditAiRules.readiness(facts(true, 40, true, 10, 10, 0, 5, 5));
        assertTrue(AuditAiRules.ready(all));
        assertEquals(4, all.size());
    }

    @Test
    void scopingOffNeedsAttention() {
        var c = AuditAiRules.readiness(facts(true, 40, false, 10, 10, 0, 5, 5)).get(1);
        assertEquals(Status.ATTENTION, c.status());
        assertTrue(c.reason().contains("every engagement"));
    }

    @Test
    void documentStorageStatusFollowsTheMove() {
        assertEquals(Status.NOT_MET, AuditAiRules.readiness(facts(true, 40, true, 0, 0, 0, 5, 5)).get(2).status());
        assertEquals(Status.ATTENTION, AuditAiRules.readiness(facts(true, 40, true, 10, 5, 2, 5, 5)).get(2).status());
        assertEquals(Status.MET, AuditAiRules.readiness(facts(true, 40, true, 10, 0, 0, 5, 5)).get(2).status());
    }

    @Test
    void missingPermissionsOrSilentLogsBlockReadiness() {
        assertFalse(AuditAiRules.ready(AuditAiRules.readiness(facts(false, 40, true, 10, 10, 0, 5, 5))));
        assertFalse(AuditAiRules.ready(AuditAiRules.readiness(facts(true, 40, true, 10, 10, 0, 0, 0))));
    }
}
