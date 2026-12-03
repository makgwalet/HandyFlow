package za.co.handyflow.platform.accountant;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** V1084: closing and reopening a client month are separate permissions, created with metadata and given to partners only. */
class AccountantPeriodPermissionTest {
    private static final Path CTL = Path.of("src/main/java/za/co/handyflow/platform/accountant/api/AccountantPeriodController.java");
    private static final Path SQL = Path.of("src/main/resources/db/migration/V1084__accountant_client_period_close.sql");

    @Test void closeAndReopenAreGuardedByTheirOwnPermissions() throws IOException {
        String c = Files.readString(CTL);
        assertTrue(c.contains("hasAuthority('ACCOUNTANT_PERIOD_CLOSE')"));
        assertTrue(c.contains("hasAuthority('ACCOUNTANT_PERIOD_REOPEN')"));
        assertFalse(c.contains("ACCOUNTANT_WRITE"), "the legacy write permission must not open closing or reopening");
    }

    @Test void migrationCreatesDescribesAndGrantsThemToSignOffHoldersOnly() throws IOException {
        String sql = Files.readString(SQL);
        assertTrue(sql.contains("(gen_random_uuid(), 'ACCOUNTANT_PERIOD_CLOSE'"));
        assertTrue(sql.contains("(gen_random_uuid(), 'ACCOUNTANT_PERIOD_REOPEN'"));
        assertTrue(sql.contains("module_key"));
        assertTrue(sql.contains("('ACCOUNTANT_PERIOD_CLOSE',  'accountant'"));
        assertTrue(sql.contains("('ACCOUNTANT_PERIOD_REOPEN', 'accountant'"));
        String grant = sql.substring(sql.indexOf("INSERT INTO role_permissions"), sql.indexOf("CREATE TABLE"));
        assertTrue(grant.contains("p.name = 'ACCOUNTANT_SIGNOFF'"));
        assertFalse(grant.contains("ACCOUNTANT_WRITE") || grant.contains("ACCOUNTANT_READ"));
    }
}
