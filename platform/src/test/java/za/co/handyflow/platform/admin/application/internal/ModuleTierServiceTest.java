package za.co.handyflow.platform.admin.application.internal;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import za.co.handyflow.platform.admin.TierBillingFacade;
import za.co.handyflow.platform.admin.application.internal.TierPricing.Period;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ModuleTierServiceTest {

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final ModuleTierService service = new ModuleTierService(jdbc);
    private final UUID tenant = UUID.randomUUID();

    @Test
    void approvingNeedsAKnownAdministrator() {
        assertThrows(HandyFlowException.class, () -> service.approvePrice(UUID.randomUUID(), null));
        verifyNoInteractions(jdbc);
    }

    @Test
    void approvingAnAlreadyApprovedPriceIsRejected() {
        when(jdbc.update(contains("SET approved = TRUE"), any(Object[].class))).thenReturn(0);
        assertThrows(HandyFlowException.class, () -> service.approvePrice(UUID.randomUUID(), UUID.randomUUID()));
    }

    @Test
    void nobodyApprovesAPriceOfTheirOwn() {
        UUID me = UUID.randomUUID(), price = UUID.randomUUID();
        when(jdbc.queryForList(contains("SELECT created_by"), eq(UUID.class), eq(price))).thenReturn(List.of(me));
        assertEquals("SECOND_PERSON", assertThrows(HandyFlowException.class, () -> service.approvePrice(price, me)).getErrorCode());
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void anApprovedPriceCannotBeWithdrawn() {
        when(jdbc.update(contains("DELETE FROM module_tier_prices"), any(Object[].class))).thenReturn(0);
        assertThrows(HandyFlowException.class, () -> service.withdrawPrice(UUID.randomUUID()));
    }

    @Test
    void unknownTierIsRejectedWhenProposingAPrice() {
        when(jdbc.query(contains("FROM module_tiers"), any(org.springframework.jdbc.core.RowMapper.class), any(Object[].class)))
                .thenReturn(List.of());
        assertThrows(HandyFlowException.class, () -> service.proposePrice("warehousing", "NOPE", Period.MONTHLY,
                new BigDecimal("1"), LocalDate.parse("2026-01-01"), UUID.randomUUID(), null));
    }

    @Test
    void negativePriceIsRejected() {
        when(jdbc.query(contains("FROM module_tiers"), any(org.springframework.jdbc.core.RowMapper.class), any(Object[].class)))
                .thenReturn(List.of(1));
        assertThrows(HandyFlowException.class, () -> service.proposePrice("warehousing", "SME", Period.MONTHLY,
                new BigDecimal("-1"), LocalDate.parse("2026-01-01"), UUID.randomUUID(), null));
    }

    private Map<String, Object> sub(String period, String from, String price) {
        Map<String, Object> m = new HashMap<>(Map.of("id", UUID.randomUUID(), "module_key", "warehousing", "tier_code", "SME", "tier_name", "SME",
                "billing_period", period, "effective_from", Date.valueOf(from), "price_snapshot", new BigDecimal(price)));
        for (String c : List.of("unit_name", "unit_amount", "units_included", "quantity")) m.put(c, null);
        return m;
    }

    private TierBillingFacade.Terms terms(Map<String, Object> row, String on) {
        when(jdbc.queryForList(contains("s.price_snapshot IS NOT NULL"), any(Object[].class))).thenReturn(List.of(row));
        when(jdbc.queryForList(contains("ORDER BY effective_from DESC"), any(Object[].class))).thenReturn(List.of(row));
        return service.termsOn(tenant, LocalDate.parse(on), LocalDate.parse(on)).get("warehousing");
    }

    @Test
    void aMonthlyPriceIsTheAgreedOneForTheCalendarMonth() {
        var t = terms(sub("MONTHLY", "2026-01-01", "100.00"), "2026-07-14");
        assertEquals(new BigDecimal("100.00"), t.amount());
        assertEquals(LocalDate.parse("2026-07-01"), t.periodStart());
        assertEquals(LocalDate.parse("2026-08-01"), t.periodEnd());
    }

    @Test
    void aYearlyPriceRunsFromItsAnniversary() {
        var first = terms(sub("ANNUAL", "2026-03-10", "1000.00"), "2026-06-01");
        assertTrue(first.annual() && first.firstYear());
        assertEquals(LocalDate.parse("2027-03-10"), first.periodEnd());
        var second = terms(sub("ANNUAL", "2026-03-10", "1000.00"), "2027-03-31");
        assertFalse(second.firstYear());
        assertEquals(LocalDate.parse("2027-03-10"), second.periodStart());
    }

    @Test
    void unitsAboveTheIncludedNumberArePartOfThePrice() {
        var row = sub("MONTHLY", "2026-01-01", "790.00");
        row.put("unit_name", "guard");
        row.put("unit_amount", new BigDecimal("39.00"));
        row.put("units_included", 0);
        row.put("quantity", 440);
        assertEquals(new BigDecimal("17950.00"), terms(row, "2026-07-01").amount());
    }
}
