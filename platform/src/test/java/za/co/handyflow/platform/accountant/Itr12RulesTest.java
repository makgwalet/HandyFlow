package za.co.handyflow.platform.accountant;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.accountant.application.internal.DeadlineRules;
import za.co.handyflow.platform.accountant.application.internal.DeadlineRules.Due;
import za.co.handyflow.platform.accountant.application.internal.DeadlineRules.Profile;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class Itr12RulesTest {
    static final Map<String, LocalDate> S2026 = Map.of(
            "ITR12_NONPROV", LocalDate.of(2026, 10, 23), "ITR12_PROV", LocalDate.of(2027, 1, 22), "ITR12T", LocalDate.of(2027, 1, 22));

    static List<Due> of(String entity, boolean provisional, Map<String, LocalDate> seasons) {
        return DeadlineRules.forClient(new Profile(entity, null, 2, false, provisional), 2026, Set.<LocalDate>of()::contains, seasons);
    }
    static Due find(List<Due> l, String type) { return l.stream().filter(d -> d.type().equals(type)).findFirst().orElse(null); }

    @Test void nonProvisionalIndividual() { assertEquals(LocalDate.of(2026, 10, 23), find(of("INDIVIDUAL", false, S2026), "ITR12").adjusted()); }
    @Test void provisionalSoleProprietor() { assertEquals(LocalDate.of(2027, 1, 22), find(of("SOLE_PROP", true, S2026), "ITR12").adjusted()); }
    @Test void trustFilesItr12tNotItr12() {
        var l = of("TRUST", true, S2026);
        assertEquals(LocalDate.of(2027, 1, 22), find(l, "ITR12T").adjusted());
        assertNull(find(l, "ITR12"));
    }
    @Test void companyHasNeither() {
        var l = of("PTY_LTD", true, S2026);
        assertNull(find(l, "ITR12")); assertNull(find(l, "ITR12T")); assertNotNull(find(l, "ITR14"));
    }
    @Test void partnershipHasNeither() {
        var l = of("PARTNERSHIP", false, S2026);
        assertNull(find(l, "ITR12")); assertNull(find(l, "ITR12T"));
    }
    @Test void yearWithoutSeasonDatesMakesNothing() { assertNull(find(of("INDIVIDUAL", false, Map.of()), "ITR12")); }
    @Test void periodYearIsTheTaxYear() { assertEquals(2026, find(of("INDIVIDUAL", false, S2026), "ITR12").periodYear()); }
}
