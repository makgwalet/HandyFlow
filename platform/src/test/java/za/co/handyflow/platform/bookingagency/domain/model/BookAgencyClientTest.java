package za.co.handyflow.platform.bookingagency.domain.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class BookAgencyClientTest {

    private BookAgencyClient client() {
        BookAgencyClient c = BookAgencyClient.create(UUID.randomUUID(), "Acme Salon", "Salon", "Africa/Johannesburg", "Thandi", "t@acme.co.za", "011 555 0100");
        c.update("Acme Salon", null, null, null, null, null, "Prefers morning calls");
        c.setMonthlyRetainerAmount(new BigDecimal("1500.00"));
        return c;
    }

    @Test
    void an_edit_that_leaves_fields_out_keeps_them() {
        BookAgencyClient c = client();
        c.update("Acme Salon & Spa", null, null, "Thandi M", "t@acme.co.za", null, null);
        assertEquals("Acme Salon & Spa", c.getTradingName());
        assertEquals("Africa/Johannesburg", c.getTimezone());
        assertEquals("011 555 0100", c.getContactPhone());
        assertEquals("Prefers morning calls", c.getNotes());
        assertEquals("Salon", c.getBusinessType());
    }

    @Test
    void sending_a_field_empty_clears_it() {
        BookAgencyClient c = client();
        c.update("Acme Salon", null, null, null, null, "", "");
        assertNull(c.getContactPhone());
        assertNull(c.getNotes());
    }

    @Test
    void the_retainer_is_kept() {
        assertEquals(new BigDecimal("1500.00"), client().getMonthlyRetainerAmount());
    }
}
