package za.co.handyflow.platform.property.application.document;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.property.application.document.LeaseDocBuilder.*;
import za.co.handyflow.platform.property.application.document.PropertyDocBuilder.Landlord;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class LeaseDocTest {
    private static final Landlord L = new Landlord("Acme Lettings", "Acme Lettings (Pty) Ltd", List.of("1 Main Rd"), null, null, null, null, null, null);
    private static final LeaseContent C = new LeaseContent("LEASE", 1, "L-A1B2C3-v1", null, "Mr Owner", List.of("owner@x.co.za"), "Thandi Nkosi", List.of("thandi@x.co.za"), "Unit 4B",
            List.of(new Term("Monthly rent", "R 8 500.00"), new Term("Deposit", "R 8 500.00")), "1. The tenant pays rent on the 1st.\n\n2. No pets without written consent.");
    private static final String HASH = "a".repeat(64);

    @Test void unsignedCopyCarriesAWatermarkAndEmptySignatureBoxes() {
        var d = LeaseDocBuilder.build(L, C, List.of(new SignerView("Landlord", "Mr Owner", null, null), new SignerView("Tenant", "Thandi Nkosi", null, null)), HASH, false, Instant.now());
        assertEquals("UNSIGNED", d.head().watermark());
        assertEquals(2, d.signatures().size());
        assertFalse(d.signatures().get(0).signed());
        assertEquals(2, d.clauseParagraphs().size());
        assertEquals(2, d.schedule().size());
        assertTrue(d.integrityLine().contains(HASH));
    }

    @Test void executedCopyShowsBothSignaturesAndNoWatermark() {
        var d = LeaseDocBuilder.build(L, C, List.of(new SignerView("Landlord", "Mr Owner", "data:image/png;base64,AAAA", "Signed electronically by Mr Owner"),
                new SignerView("Tenant", "Thandi Nkosi", "data:image/png;base64,BBBB", "Signed electronically by Thandi Nkosi")), HASH, true, Instant.now());
        assertFalse(d.head().hasWatermark());
        assertTrue(d.signatures().stream().allMatch(SignBlock::signed));
        assertTrue(d.executed());
    }

    @Test void anAmendmentSaysSo() {
        var c = new LeaseContent("AMENDMENT", 2, "L-A1B2C3-v2", "Rent changes from 1 January 2027.", "Mr Owner", List.of(), "Thandi Nkosi", List.of(), "Unit 4B", List.of(), "");
        var d = LeaseDocBuilder.build(L, c, List.of(), HASH, false, Instant.now());
        assertEquals("Lease amendment", d.head().kind());
        assertEquals("Rent changes from 1 January 2027.", d.amendmentNote());
        assertTrue(d.clauseParagraphs().isEmpty());
    }
}
