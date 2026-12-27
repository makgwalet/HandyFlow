package za.co.handyflow.platform.privacy.application;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExportWriterTest {

    @Test @DisplayName("A cell that a spreadsheet would run as a formula gets an apostrophe; a negative amount does not")
    void formulas() {
        assertEquals("'=1+1", ExportWriter.cell("=1+1"));
        assertEquals("\"'@SUM(A1,A2)\"", ExportWriter.cell("@SUM(A1,A2)"));
        assertEquals("'-1+cmd", ExportWriter.cell("-1+cmd"));
        assertEquals("-150.25", ExportWriter.cell("-150.25"));
        assertEquals("\"a \"\"b\"\"\"", ExportWriter.cell("a \"b\""));
        assertEquals("", ExportWriter.cell(null));
    }

    @Test @DisplayName("Columns that open something are left out; dates and flags about them are not")
    void secrets() {
        for (String c : new String[]{"password_hash", "mfa_secret_enc", "refresh_token", "token", "pin_hash", "api_key_hash"}) assertTrue(TenantTables.secret(new TenantTables.Column(c, "character varying")), c);
        assertFalse(TenantTables.secret(new TenantTables.Column("password_changed_at", "timestamp with time zone")));
        assertFalse(TenantTables.secret(new TenantTables.Column("description", "text")));
    }
}
