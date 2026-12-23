package za.co.handyflow.platform.warehousing.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Finer warehouse rights, slice 2 (V1480). Reads the source: each new right is accepted next to the old ones on exactly the
 * endpoints it was meant for, the old rights still work there, and the approval endpoints did not change.
 */
class WhseFinerRightsSlice2WiringTest {

    private static final String API = "src/main/java/za/co/handyflow/platform/warehousing/api/";
    private static final String MIGRATION = "src/main/resources/db/migration/V1480__warehousing_finer_rights_slice2.sql";

    private static String read(String path) throws IOException { return Files.readString(Path.of(path)); }

    /** The @PreAuthorize text that belongs to the endpoint whose mapping line is exactly {@code mapping} (the nearest one). */
    private static String auth(String file, String mapping) throws IOException {
        String[] lines = read(API + file).split("\n");
        int at = -1;
        for (int i = 0; i < lines.length; i++) if (lines[i].strip().equals(mapping)) { assertThat(at).as("duplicate " + mapping).isEqualTo(-1); at = i; }
        assertThat(at > -1).as(mapping + " in " + file).isTrue();
        for (int d = 0; d < 5; d++) {
            for (int i : new int[]{at + d, at - d}) {
                if (i >= 0 && i < lines.length && lines[i].contains("@PreAuthorize(")) return resolve(file, lines[i]);
            }
        }
        throw new AssertionError("no @PreAuthorize near " + mapping);
    }

    /** When the annotation names a constant (for example {@code @PreAuthorize(APPROVE)}) returns the constant's text instead. */
    private static String resolve(String file, String annotationLine) throws IOException {
        String inner = annotationLine.strip().replaceFirst("^@PreAuthorize\\(", "");
        inner = inner.substring(0, inner.lastIndexOf(')'));
        if (inner.matches("[A-Z_]+")) return constant(file, inner);
        return annotationLine;
    }

    private static String constant(String file, String name) throws IOException {
        for (String l : read(API + file).split("\n")) if (l.contains("String " + name + " =")) return l;
        throw new AssertionError(name);
    }

    private static void accepts(String text, String... rights) {
        for (String r : rights) assertThat(text.contains("'WAREHOUSING_" + r + "'")).as(r + " in " + text).isTrue();
    }

    private static void refuses(String text, String... rights) {
        for (String r : rights) assertThat(text.contains("'WAREHOUSING_" + r + "'")).as(r + " not in " + text).isFalse();
    }

    @Test
    void pickAndPackAreAcceptedOnTheTaskStepsOrderPickAndPackAndPacking() throws IOException {
        for (String m : new String[]{"@PostMapping(\"/{id}/claim\")", "@PostMapping(\"/{id}/release\")", "@PostMapping(\"/{id}/complete\")"})
            accepts(auth("WhseTaskController.java", m), "PICK_PACK", "MANAGE", "ADMIN");
        accepts(auth("WhseOutboundOrderController.java", "@PostMapping(\"/outbound-orders/{id}/lines/{lineId}/pick\")"), "PICK_PACK", "MANAGE", "ADMIN");
        accepts(auth("WhseOutboundOrderController.java", "@PostMapping(\"/outbound-orders/{id}/pack\")"), "PICK_PACK", "MANAGE", "ADMIN");
        accepts(constant("WhsePackingController.java", "WRITE"), "PICK_PACK", "MANAGE", "ADMIN");
    }

    @Test
    void pickAndPackAreNotAcceptedOnShipCancelResolveShortOrSync() throws IOException {
        refuses(auth("WhseOutboundOrderController.java", "@PostMapping(\"/outbound-orders/{id}/ship\")"), "PICK_PACK");
        refuses(auth("WhseOutboundOrderController.java", "@PostMapping(\"/outbound-orders/{id}/cancel\")"), "PICK_PACK");
        refuses(auth("WhseTaskController.java", "@PostMapping(\"/{id}/resolve-short\")"), "PICK_PACK");
        refuses(auth("WhseTaskController.java", "@PostMapping(\"/{id}/cancel\")"), "PICK_PACK");
        refuses(auth("WhseTaskController.java", "@PostMapping(\"/putaway/sync\")"), "PICK_PACK");
    }

    @Test
    void countIsAcceptedToStartEnterAndSubmitButNotToApproveCloseOrCancel() throws IOException {
        accepts(auth("WhseCycleCountController.java", "@PostMapping"), "COUNT", "MANAGE", "ADMIN");
        accepts(auth("WhseCycleCountController.java", "@PutMapping(\"/{id}/lines/{lineId}\")"), "COUNT", "MANAGE", "ADMIN");
        accepts(auth("WhseCycleCountController.java", "@PostMapping(\"/{id}/submit\")"), "COUNT", "MANAGE", "ADMIN");
        String approve = auth("WhseCycleCountController.java", "@PostMapping(\"/{id}/lines/{lineId}/approve\")");
        assertThat(approve.contains("APPROVE")).isTrue();
        refuses(approve, "COUNT");
        refuses(auth("WhseCycleCountController.java", "@PostMapping(\"/{id}/close\")"), "COUNT");
        refuses(auth("WhseCycleCountController.java", "@PostMapping(\"/{id}/cancel\")"), "COUNT");
    }

    @Test
    void tariffManageDraftsTariffsAndTermsButCannotApproveOrSwitchTheApprovalRule() throws IOException {
        accepts(auth("WhseTariffController.java", "@PostMapping(\"/storage-tariffs\")"), "TARIFF_MANAGE", "ADMIN");
        accepts(auth("WhseTariffController.java", "@PostMapping(\"/billing-terms\")"), "TARIFF_MANAGE", "ADMIN");
        refuses(auth("WhseTariffController.java", "@PutMapping(\"/tariff-approval-rule\")"), "TARIFF_MANAGE");
        refuses(auth("WhseTariffController.java", "@PostMapping(\"/tariff-requests/{id}/approve\")"), "TARIFF_MANAGE", "ADMIN");
        refuses(auth("WhseTariffController.java", "@PostMapping(\"/tariff-requests/{id}/reject\")"), "TARIFF_MANAGE", "ADMIN");
    }

    @Test
    void configIsAcceptedOnSettingsWarehousesAndBillableDaysAndStillAdmin() throws IOException {
        accepts(auth("WhseSettingsController.java", "@PutMapping"), "CONFIG", "ADMIN");
        accepts(constant("WhseWarehouseController.java", "ADMIN"), "CONFIG", "ADMIN");
        String days = read(API + "WhseBillingDayController.java");
        int writes = 0, at = 0;
        while ((at = days.indexOf("@PreAuthorize(\"hasAnyAuthority('WAREHOUSING_ADMIN','WAREHOUSING_CONFIG')\")", at)) > -1) { writes++; at++; }
        assertThat(writes).isEqualTo(4);
    }

    @Test
    void migrationCreatesTheFourRightsAndGrantsThemOnlyToTheRolesThatDoTheWorkToday() throws IOException {
        String m = read(MIGRATION);
        for (String r : new String[]{"PICK_PACK", "COUNT", "TARIFF_MANAGE", "CONFIG"}) assertThat(m.contains("'WAREHOUSING_" + r + "'")).isTrue();
        assertThat(m.contains("op.name IN ('WAREHOUSING_MANAGE', 'WAREHOUSING_ADMIN')")).isTrue();
        assertThat(m.contains("np.name IN ('WAREHOUSING_PICK_PACK', 'WAREHOUSING_COUNT')")).isTrue();
        assertThat(m.contains("op.name = 'WAREHOUSING_ADMIN'")).isTrue();
        assertThat(m.contains("np.name IN ('WAREHOUSING_TARIFF_MANAGE', 'WAREHOUSING_CONFIG')")).isTrue();
        assertThat(m.contains("ON CONFLICT (name) DO NOTHING")).isTrue();
    }
}
