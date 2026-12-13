package za.co.handyflow.platform.contracting.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.contracting.domain.model.OtpChannelRules.Channel;

import static org.junit.jupiter.api.Assertions.*;

class OtpChannelRulesTest {
    @Test
    void phoneFirstThenEmailThenNothing() {
        assertEquals(Channel.SMS, OtpChannelRules.first("0821234567", "a@b.co.za"));
        assertEquals(Channel.EMAIL, OtpChannelRules.first(null, "a@b.co.za"));
        assertEquals(Channel.EMAIL, OtpChannelRules.first("  ", "a@b.co.za"));
        assertEquals(Channel.NONE, OtpChannelRules.first(null, null));
        assertEquals(Channel.NONE, OtpChannelRules.first("", " "));
    }

    @Test
    void emailIsTheFallbackOnlyWhenTheTextFailedAndThereIsAnAddress() {
        assertTrue(OtpChannelRules.emailFallback(false, "a@b.co.za"));
        assertFalse(OtpChannelRules.emailFallback(true, "a@b.co.za"));
        assertFalse(OtpChannelRules.emailFallback(false, null));
    }

    @Test
    void emailsAreMasked() {
        assertEquals("t***@acme.co.za", OtpChannelRules.maskEmail("thandi@acme.co.za"));
        assertNull(OtpChannelRules.maskEmail(null));
        assertEquals("***", OtpChannelRules.maskEmail("nonsense"));
    }
}
