package za.co.handyflow.platform.accountant;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.accountant.application.internal.ClientEditRules;
import za.co.handyflow.platform.accountant.dto.UpdateClientRequest;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class ClientEditRulesTest {

    private static UpdateClientRequest req(String trading, String taxRef, String vat, String cat,
                                           Integer ye, String email, String risk) {
        return new UpdateClientRequest(trading, null, null, taxRef, vat, cat, ye, email, null, risk,
                null, null, null, null, null, null, null);
    }

    private static String code(Runnable r) {
        return assertThrows(HandyFlowException.class, r::run).getErrorCode();
    }

    @Test void emptyRequestIsValid() {
        assertDoesNotThrow(() -> ClientEditRules.validate(req(null, null, null, null, null, null, null)));
    }

    @Test void blankTradingNameRefused() {
        assertEquals("TRADING_NAME_REQUIRED", code(() -> ClientEditRules.validate(req("  ", null, null, null, null, null, null))));
    }

    @Test void taxReferenceMustBeTenDigits() {
        assertEquals("TAX_REF_INVALID", code(() -> ClientEditRules.validate(req(null, "12345", null, null, null, null, null))));
        assertDoesNotThrow(() -> ClientEditRules.validate(req(null, "123 456 7890", null, null, null, null, null)));
    }

    @Test void vatNumberMustStartWithFour() {
        assertEquals("VAT_NUMBER_INVALID", code(() -> ClientEditRules.validate(req(null, null, "1234567890", null, null, null, null))));
        assertDoesNotThrow(() -> ClientEditRules.validate(req(null, null, "4123456789", null, null, null, null)));
    }

    @Test void vatCategoriesAToF() {
        for (String c : new String[]{"A", "B", "C", "D", "E", "F", "d"})
            assertDoesNotThrow(() -> ClientEditRules.validate(req(null, null, null, c, null, null, null)));
        assertEquals("VAT_CATEGORY_INVALID", code(() -> ClientEditRules.validate(req(null, null, null, "G", null, null, null))));
    }

    @Test void vatCategoryNeedsVatNumber() {
        assertEquals("VAT_NUMBER_REQUIRED", code(() -> ClientEditRules.checkVatPair(null, "A")));
        assertEquals("VAT_NUMBER_REQUIRED", code(() -> ClientEditRules.checkVatPair("", "B")));
        assertDoesNotThrow(() -> ClientEditRules.checkVatPair("4123456789", "A"));
        assertDoesNotThrow(() -> ClientEditRules.checkVatPair(null, null));
    }

    @Test void riskAndEmail() {
        assertEquals("RISK_INVALID", code(() -> ClientEditRules.validate(req(null, null, null, null, null, null, "SEVERE"))));
        assertEquals("EMAIL_INVALID", code(() -> ClientEditRules.validate(req(null, null, null, null, null, "nope", null))));
        assertDoesNotThrow(() -> ClientEditRules.validate(req(null, null, null, null, null, "a@b.co.za", "high")));
    }

    @Test void tcsPinNeedsExpiryInTheFuture() {
        LocalDate today = LocalDate.of(2026, 12, 7);
        assertEquals("TCS_EXPIRY_REQUIRED", code(() -> ClientEditRules.validateTcsPin("123", null, today)));
        assertEquals("TCS_EXPIRY_PAST", code(() -> ClientEditRules.validateTcsPin("123", today.minusDays(1), today)));
        assertEquals("TCS_PIN_REQUIRED", code(() -> ClientEditRules.validateTcsPin("", today.plusDays(5), today)));
        assertDoesNotThrow(() -> ClientEditRules.validateTcsPin("123", today, today));
        assertDoesNotThrow(() -> ClientEditRules.validateTcsPin(null, null, today)); // clear
    }

    @Test void onlyCategoryOrYearEndChangeTheCalendar() {
        assertTrue(ClientEditRules.affectsDeadlines("A", "B", 2, 2));
        assertTrue(ClientEditRules.affectsDeadlines("A", "A", 2, 6));
        assertFalse(ClientEditRules.affectsDeadlines("A", "a", 2, 2));
        assertFalse(ClientEditRules.affectsDeadlines(null, "", 2, 2));
    }
}
