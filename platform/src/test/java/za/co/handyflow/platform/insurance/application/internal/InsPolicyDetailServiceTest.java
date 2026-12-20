package za.co.handyflow.platform.insurance.application.internal;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class InsPolicyDetailServiceTest {
    @Test void fileNamesLoseFoldersAndOddCharacters() {
        assertEquals("schedule.pdf", InsPolicyDetailService.safeName("C:\\Users\\me\\schedule.pdf"));
        assertEquals("passwd", InsPolicyDetailService.safeName("../../etc/passwd"));
        assertEquals("a_b_c.pdf", InsPolicyDetailService.safeName("a<b>c.pdf"));
        assertEquals("document", InsPolicyDetailService.safeName(".."));
        assertEquals("document", InsPolicyDetailService.safeName(null));
        assertEquals("document", InsPolicyDetailService.safeName("   "));
    }
}
