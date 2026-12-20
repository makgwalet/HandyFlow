package za.co.handyflow.platform.property.application.document;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static za.co.handyflow.platform.property.application.document.PropertyDocBuilder.*;

class OwnerStatementDocTest {
    private static BigDecimal bd(String s) { return new BigDecimal(s); }
    private static final Landlord L = new Landlord("Sunrise Agency", null, List.of("1 Main Rd"), null, null, null, null, null, "Questions? Call us.");

    private static OwnerStatementInput input(String carried, boolean paid) {
        return new OwnerStatementInput("OS-2026-00001", "Mr Naidoo", List.of("naidoo@example.com"), 2026, 12, bd("50000"), bd("4000"), bd("600"), bd("2500"), bd("0"), bd("1000"),
                bd("41900"), bd(carried), paid, paid ? LocalDate.of(2027, 1, 7) : null, paid ? "PAY-77" : null,
                List.of(new OwnerUnitLine("1A", "Thandi", bd("8500"), bd("8500"), bd("0")), new OwnerUnitLine("2B", "Pieter", bd("9000"), bd("0"), bd("9000"))),
                List.of(new OwnerDeductionLine(LocalDate.of(2026, 12, 10), "Geyser repair", "Plumb Co", bd("2173.91"), bd("326.09"))),
                bd("400000"), bd("32000"), bd("300000"));
    }

    @Test void shows_the_waterfall_units_and_deductions() {
        var d = ownerStatement(L, input("0", false), Instant.parse("2026-12-31T10:00:00Z"));
        assertEquals("OS-2026-00001", d.head().number());
        assertEquals("R41,900.00", d.payoutAmount());
        assertEquals("To be paid to you", d.payoutLabel());
        assertEquals(2, d.units().size());
        assertEquals("In arrears", d.units().get(1).status());
        assertEquals("R17,500.00", d.totalCharged());
        assertEquals("R8,500.00", d.totalCollected());
        assertEquals(2, d.deductions().size());                       // commission, then the geyser
        assertEquals("R7,100.00", d.totalDeductions());              // 4,000 + 600 + 2,500
        assertEquals(3, d.ytd().size());
    }

    @Test void paid_and_carried_forward_wording() {
        assertEquals("Paid to you", ownerStatement(L, input("0", true), Instant.now()).payoutLabel());
        var c = ownerStatement(L, input("-2100", false), Instant.now());
        assertEquals("Nothing to pay this month", c.payoutLabel());
        assertTrue(c.payoutNote().contains("carried"));
    }
}
