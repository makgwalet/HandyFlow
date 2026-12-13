package za.co.handyflow.platform.contracting.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.contracting.domain.model.ContractFeatureRules.Feature;

import java.time.Instant;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class ContractFeatureRulesTest {
    private static final String ID = "/api/v1/contracts/123e4567-e89b-12d3-a456-426614174000";

    @Test
    void optionalRoutesMapToTheirFeature() {
        assertEquals(Feature.NEGOTIATION, ContractFeatureRules.featureFor(ID + "/negotiation/sessions"));
        assertEquals(Feature.CLAUSES, ContractFeatureRules.featureFor(ID + "/clauses/insert"));
        assertEquals(Feature.CLAUSES, ContractFeatureRules.featureFor("/api/v1/contracts/clauses/abc"));
        assertEquals(Feature.RISK, ContractFeatureRules.featureFor(ID + "/risk-assessments"));
        assertEquals(Feature.RISK, ContractFeatureRules.featureFor("/api/v1/contracts/risk-rules"));
        assertEquals(Feature.AUTHORITY, ContractFeatureRules.featureFor("/api/v1/contracts/authority/grants"));
        assertEquals(Feature.CONFIDENTIALITY, ContractFeatureRules.featureFor(ID + "/confidentiality"));
        assertEquals(Feature.SHARING, ContractFeatureRules.featureFor(ID + "/sharing"));
    }

    @Test
    void coreRoutesNeedNoFeature() {
        assertNull(ContractFeatureRules.featureFor("/api/v1/contracts"));
        assertNull(ContractFeatureRules.featureFor(ID));
        assertNull(ContractFeatureRules.featureFor(ID + "/parties"));
        assertNull(ContractFeatureRules.featureFor(ID + "/send-for-signing"));
        assertNull(ContractFeatureRules.featureFor("/api/v1/contracts/templates"));
        assertNull(ContractFeatureRules.featureFor("/api/v1/contracts/approvals/x"));
        assertNull(ContractFeatureRules.featureFor("/api/v1/contracts/usage"));
        assertNull(ContractFeatureRules.featureFor(null));
    }

    @Test
    void usageMonthIsTheSouthAfricanMonth() {
        // 22:30 UTC on 31 Jan is already 1 Feb in Johannesburg
        assertEquals(LocalDate.of(2027, 2, 1), ContractUsageRules.period(Instant.parse("2027-01-31T22:30:00Z")));
        assertEquals(LocalDate.of(2027, 1, 1), ContractUsageRules.period(Instant.parse("2027-01-31T21:30:00Z")));
    }
}
