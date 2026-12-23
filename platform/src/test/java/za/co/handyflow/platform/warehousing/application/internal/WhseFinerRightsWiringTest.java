package za.co.handyflow.platform.warehousing.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Finer warehouse rights, slice 1 (V1479). Reads the source: the new rights are accepted next to the old ones, nothing
 * that worked before stopped working, and the migration grants the new rights to the roles that can do the work today.
 */
class WhseFinerRightsWiringTest {

    private static final String API = "src/main/java/za/co/handyflow/platform/warehousing/api/";
    private static final String MIGRATION = "src/main/resources/db/migration/V1479__warehousing_finer_rights_slice1.sql";

    private static String read(String path) throws IOException { return Files.readString(Path.of(path)); }

    private static String line(String file, String needle) throws IOException {
        for (String l : read(API + file).split("\n")) if (l.contains(needle)) return l;
        throw new AssertionError(needle + " not found in " + file);
    }

    @Test
    void receivingAcceptsReceiveAndStillAcceptsManageAndAdmin() throws IOException {
        String w = line("WhseReceivingController.java", "String WRITE =");
        assertThat(w.contains("WAREHOUSING_RECEIVE")).isTrue();
        assertThat(w.contains("WAREHOUSING_MANAGE")).isTrue();
        assertThat(w.contains("WAREHOUSING_ADMIN")).isTrue();
    }

    @Test
    void inspectionStillNeedsTheQualityRightOnly() throws IOException {
        String q = line("WhseReceivingController.java", "String QC =");
        assertThat(q.contains("WAREHOUSING_QC_RELEASE")).isTrue();
        assertThat(q.contains("WAREHOUSING_RECEIVE")).isFalse();
        assertThat(q.contains("WAREHOUSING_MANAGE")).isFalse();
    }

    @Test
    void dispatchAcceptsDispatchAndStillAcceptsManageAndAdmin() throws IOException {
        String w = line("WhseDispatchController.java", "String WRITE =");
        assertThat(w.contains("WAREHOUSING_DISPATCH")).isTrue();
        assertThat(w.contains("WAREHOUSING_MANAGE")).isTrue();
        assertThat(w.contains("WAREHOUSING_ADMIN")).isTrue();
    }

    @Test
    void generatingAnInvoiceAcceptsPrepareAndStillAdmin() throws IOException {
        String s = read(API + "WhseBillingController.java");
        int at = s.indexOf("/billing-invoices/generate");
        assertThat(at > -1).isTrue();
        String next = s.substring(at, s.indexOf("\n", s.indexOf("@PreAuthorize", at)));
        assertThat(next.contains("WAREHOUSING_BILLING_PREPARE")).isTrue();
        assertThat(next.contains("WAREHOUSING_ADMIN")).isTrue();
    }

    @Test
    void approvingAnInvoiceIsStillOnlyForTheApprovalRight() throws IOException {
        String s = read(API + "WhseBillingController.java");
        int at = s.indexOf("/billing-invoices/{id}/approve");
        String pre = s.substring(at, s.indexOf("\n", s.indexOf("@PreAuthorize", at)));
        assertThat(pre.contains("WAREHOUSING_BILLING_APPROVE")).isTrue();
        assertThat(pre.contains("WAREHOUSING_BILLING_PREPARE")).isFalse();
        assertThat(pre.contains("WAREHOUSING_ADMIN")).isFalse();
    }

    @Test
    void migrationCreatesAllThreeRightsAndGrantsThemToTheRolesThatDoTheWorkToday() throws IOException {
        String m = read(MIGRATION);
        for (String r : new String[]{"WAREHOUSING_RECEIVE", "WAREHOUSING_DISPATCH", "WAREHOUSING_BILLING_PREPARE"})
            assertThat(m.contains("'" + r + "'")).isTrue();
        // receive and dispatch go to MANAGE and ADMIN holders; prepare only to ADMIN holders
        assertThat(m.contains("op.name IN ('WAREHOUSING_MANAGE', 'WAREHOUSING_ADMIN')")).isTrue();
        assertThat(m.contains("op.name = 'WAREHOUSING_ADMIN'")).isTrue();
        assertThat(m.contains("ON CONFLICT (name) DO NOTHING")).isTrue();
        assertThat(m.contains("ON CONFLICT DO NOTHING")).isTrue();
    }

    @Test
    void migrationMarksPrepareFinancialAndTheOthersNormal() throws IOException {
        String m = read(MIGRATION);
        assertThat(m.contains("'WAREHOUSING_BILLING_PREPARE', 'warehousing', 'billing',   'PREPARE', 'FINANCIAL'")).isTrue();
        assertThat(m.contains("'WAREHOUSING_RECEIVE',         'warehousing', 'receiving', 'WRITE',   'NORMAL'")).isTrue();
        assertThat(m.contains("'WAREHOUSING_DISPATCH',        'warehousing', 'dispatch',  'WRITE',   'NORMAL'")).isTrue();
    }
}
