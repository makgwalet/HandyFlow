package za.co.handyflow.platform.contracting.domain;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.contracting.domain.model.ESigningRules;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class ESigningRulesTest {
    @Test
    void stopsAWillABillOfExchangeAndASaleOfLandByTitle() {
        assertNotNull(ESigningRules.problem("OTHER", "Last Will and Testament of J Smith", null, null));
        assertNotNull(ESigningRules.problem(null, "BILL OF EXCHANGE no 4", null, null));
        assertNotNull(ESigningRules.problem("OTHER", "Sale of land at 12 Main Road", null, null));
    }

    @Test
    void stopsALeaseOfMoreThanTwentyYearsButNotExactlyTwenty() {
        LocalDate start = LocalDate.of(2027, 1, 1);
        assertNotNull(ESigningRules.problem("LEASE", "Office lease", start, LocalDate.of(2047, 1, 2)));
        assertNull(ESigningRules.problem("LEASE", "Office lease", start, LocalDate.of(2047, 1, 1)));
        assertNull(ESigningRules.problem("EQUIPMENT_HIRE", "Crane hire", start, LocalDate.of(2060, 1, 1)));
    }

    @Test
    void lettingOrdinaryAndIncompleteContractsThroughNeverFailsOnNulls() {
        assertNull(ESigningRules.problem("SERVICE_AGREEMENT", "Facilities Maintenance SLA", LocalDate.of(2027, 1, 1), LocalDate.of(2028, 12, 31)));
        assertNull(ESigningRules.problem(null, null, null, null));
        assertNull(ESigningRules.problem("LEASE", "Office lease", null, null));
    }
}
