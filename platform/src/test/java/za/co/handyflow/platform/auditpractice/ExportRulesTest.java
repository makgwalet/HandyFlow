package za.co.handyflow.platform.auditpractice;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.auditpractice.application.internal.ExportRules;

import java.time.OffsetDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ExportRulesTest {
    @Test void namesAreSafeInsideAZip() {
        assertEquals("WP-A.1", ExportRules.safeName("WP A.1"));
        assertEquals("item", ExportRules.safeName(null));
        assertEquals("item", ExportRules.safeName("  "));
        assertEquals("item", ExportRules.safeName("../.."));
        assertFalse(ExportRules.safeName("../../etc/passwd").contains("/"));
        assertFalse(ExportRules.safeName("a\\b").contains("\\"));
        assertEquals(80, ExportRules.safeName("x".repeat(200)).length());
    }
    @Test void indexListsEveryFileAndStatesTheLimits() {
        String s = ExportRules.index("ENG-001", "FY2026 audit", OffsetDateTime.parse("2026-12-10T10:00:00Z"), "u1",
                List.of(new ExportRules.Item("engagement.json", "The engagement"), new ExportRules.Item("workpapers/A1.json", "Workpaper A1")));
        assertTrue(s.contains("ENG-001 - FY2026 audit"));
        assertTrue(s.contains("Contents (2 files)"));
        assertTrue(s.contains("workpapers/A1.json - Workpaper A1"));
        assertTrue(s.contains("not an attached file"));
        assertTrue(s.contains("access log"));
    }
}
