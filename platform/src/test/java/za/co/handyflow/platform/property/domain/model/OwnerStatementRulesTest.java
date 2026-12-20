package za.co.handyflow.platform.property.domain.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class OwnerStatementRulesTest {
    private static BigDecimal bd(String s) { return new BigDecimal(s); }

    @Test void commission_vat_expenses_and_reserve() {
        // collected 50,000; 8% = 4,000 + VAT 600; costs 2,500; reserve 1,000 -> payout 41,900
        var r = OwnerStatementRules.compute(bd("50000"), bd("8"), true, bd("15"), bd("2500"), bd("1000"), bd("0"));
        assertEquals(bd("4000.00"), r.commissionExcl()); assertEquals(bd("600.00"), r.commissionVat());
        assertEquals(bd("1000.00"), r.reserve()); assertEquals(bd("41900.00"), r.payout()); assertEquals(bd("0.00"), r.carriedForward());
    }

    @Test void no_vat_when_the_agency_is_not_charging_it() {
        var r = OwnerStatementRules.compute(bd("10000"), bd("10"), false, bd("15"), bd("0"), bd("0"), bd("0"));
        assertEquals(bd("0.00"), r.commissionVat()); assertEquals(bd("9000.00"), r.payout());
    }

    @Test void a_bad_month_is_carried_forward_and_nothing_is_paid() {
        var r = OwnerStatementRules.compute(bd("1000"), bd("10"), false, bd("15"), bd("3000"), bd("500"), bd("0"));
        assertEquals(bd("0.00"), r.payout()); assertEquals(bd("0.00"), r.reserve()); assertEquals(bd("-2100.00"), r.carriedForward());
        var next = OwnerStatementRules.compute(bd("9000"), bd("10"), false, bd("15"), bd("0"), bd("0"), r.carriedForward());
        assertEquals(bd("6000.00"), next.payout()); assertEquals(bd("0.00"), next.carriedForward());
    }

    @Test void reserve_never_takes_more_than_there_is() {
        var r = OwnerStatementRules.compute(bd("1000"), bd("0"), false, bd("15"), bd("800"), bd("500"), bd("0"));
        assertEquals(bd("200.00"), r.reserve()); assertEquals(bd("0.00"), r.payout());
    }
}
