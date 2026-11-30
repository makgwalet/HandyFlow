package za.co.handyflow.platform.catalogue.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class LifecycleRulesTest {
    @Test
    void aVariantThatWentDownWithItsParentComesBackWithIt() {
        assertThat(LifecycleRules.resumesWithParent(CatalogueItemStatus.SUSPENDED, CatalogueItemStatus.SUSPENDED)).isTrue();
    }

    @Test
    void aVariantInAnotherStatusIsLeftAlone() {
        assertThat(LifecycleRules.resumesWithParent(CatalogueItemStatus.DISCONTINUED, CatalogueItemStatus.SUSPENDED)).isFalse();
        assertThat(LifecycleRules.resumesWithParent(CatalogueItemStatus.ACTIVE, CatalogueItemStatus.SUSPENDED)).isFalse();
    }

    @Test
    void nothingResumesFromAStatusThatCannotBecomeActive() {
        assertThat(LifecycleRules.resumesWithParent(CatalogueItemStatus.ARCHIVED, CatalogueItemStatus.ARCHIVED)).isFalse();
    }

    @Test
    void anItemInNoPackageOrChannelCanBeDeleted() {
        assertThat(LifecycleRules.deleteBlocker("Cement", List.of(), List.of())).isNull();
        assertThat(LifecycleRules.deleteBlocker("Cement", null, null)).isNull();
    }

    @Test
    void theBlockerNamesWhatUsesTheItem() {
        String m = LifecycleRules.deleteBlocker("Cement", List.of("Builder kit"), List.of("Web shop", "POS", "Van", "Depot"));
        assertThat(m).contains("part of the package Builder kit").contains("published on Web shop, POS, Van and 1 more").contains("archive it instead");
    }

    @Test
    void anOpenQuoteOrScheduleAlsoBlocksDeletion() {
        String m = LifecycleRules.deleteBlocker("Cement", List.of(), List.of(), List.of("open quote Q-0012", "recurring schedule 'Monthly supply'"));
        assertThat(m).contains("'Cement' cannot be deleted yet.").contains("still used in open quote Q-0012, recurring schedule 'Monthly supply'").contains("archive it instead");
        assertThat(LifecycleRules.deleteBlocker("Cement", List.of(), List.of(), List.of())).isNull();
        assertThat(LifecycleRules.deleteBlocker("Cement", null, null, null)).isNull();
    }
}
