package za.co.handyflow.platform.shared;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.SupportGate.Hidden;

import java.util.EnumSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SupportMaskTest {

    private static final Set<Hidden> ALL = EnumSet.allOf(Hidden.class);

    private static String mask(String json, Set<Hidden> hidden) throws Exception { return SupportMask.mask(new ObjectMapper().readTree(json), hidden).toString(); }

    @Test @DisplayName("Sensitive values go at any depth, and the shape of the answer stays")
    void anyDepth() throws Exception {
        assertEquals("{\"items\":[{\"name\":\"A\",\"id_number\":\"Hidden\",\"pay\":{\"netPay\":null},\"allergies\":[]}]}",
                mask("{\"items\":[{\"name\":\"A\",\"id_number\":\"x\",\"pay\":{\"netPay\":12.5},\"allergies\":[\"nuts\"]}]}", ALL));
    }

    @Test @DisplayName("An identity number inside a text goes too; a barcode stays")
    void insideText() throws Exception {
        assertEquals("{\"note\":\"ID Hidden, barcode 6001234567890\"}", mask("{\"note\":\"ID 8001015009087, barcode 6001234567890\"}", ALL));
    }

    @Test @DisplayName("What the customer allowed is shown, the other kinds are not; passwords never")
    void allowed() throws Exception {
        String s = mask("{\"diagnosis\":\"flu\",\"grossSalary\":1,\"apiKey\":\"k\"}", EnumSet.of(Hidden.PAYROLL, Hidden.IDENTITY));
        assertTrue(s.contains("flu"));
        assertFalse(s.contains("\"k\"") || s.contains(":1"));
    }

    @Test @DisplayName("Ordinary business fields are not touched")
    void ordinary() {
        for (String f : new String[]{"id", "customerId", "invoiceNumber", "total", "status", "email", "createdAt", "vatNumber", "description", "tokenVersion", "quantity", "unitPrice"}) assertFalse(SupportMask.covers(f, ALL), f);
        for (String f : new String[]{"idNumber", "bankAccountNumber", "dateOfBirth", "basicSalary", "netPay", "diagnosisCode", "medicalAidNumber", "passwordHash"}) assertTrue(SupportMask.covers(f, ALL), f);
    }
}
