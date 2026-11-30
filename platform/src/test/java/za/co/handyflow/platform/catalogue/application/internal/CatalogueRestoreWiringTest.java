package za.co.handyflow.platform.catalogue.application.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** Reads the source to check restore is wired to its rules and guarded (the service needs Spring). */
class CatalogueRestoreWiringTest {
    private static String read(String p) throws Exception { return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/catalogue/" + p)); }

    @Test
    void restoreChecksTheRulesBeforeChangingAnything() throws Exception {
        String s = read("application/internal/CatalogueService.java");
        int at = s.indexOf("public CatalogueItemResponse restoreItem");
        assertThat(at).isGreaterThan(0);
        assertThat(s.indexOf("RestoreRules.problem(", at)).isLessThan(s.indexOf("item.restore();", at));
        assertThat(s).contains("RestoreRules.deletedTogether(deletedAt, v.getDeletedAt())");
        assertThat(s).contains("CatalogueAuditAction.RESTORED");
    }

    @Test
    void restoredItemsComeBackAsDraftsAndOnlyArchiversMayRestore() throws Exception {
        assertThat(read("domain/model/CatalogueItem.java")).contains("this.status = CatalogueItemStatus.DRAFT;");
        String c = read("api/CatalogueController.java");
        for (String path : new String[]{"\"/items/deleted\"", "\"/items/{id}/restore\""}) {
            int at = c.indexOf(path);
            assertThat(at).isGreaterThan(0);
            assertThat(c.substring(at, at + 80)).contains("@PreAuthorize(ARCHIVE)");
        }
    }
}
