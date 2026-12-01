package za.co.handyflow.platform.crm;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** Reads the source: reading a whole customer list loads tags in batches, and an account with no segments reads no customers. */
class CrmSegmentScaleWiringTest {
    private static final Path MAIN = Path.of("src/main/java/za/co/handyflow/platform/crm");

    @Test void tagsAreLoadedInBatches() throws Exception {
        String s = Files.readString(MAIN.resolve("domain/model/Customer.java"));
        int i = s.indexOf("private Set<String> tags");
        assertThat(s.substring(Math.max(0, i - 400), i)).contains("@org.hibernate.annotations.BatchSize(size = 200)").contains("@ElementCollection(fetch = FetchType.LAZY)");
    }

    @Test void listSkipsTheCustomerReadWhenThereAreNoSegments() throws Exception {
        String s = Files.readString(MAIN.resolve("application/internal/SegmentService.java"));
        String list = s.substring(s.indexOf("public List<SegmentResponse> list"), s.indexOf("public SegmentResponse create"));
        assertThat(list.indexOf("segments.isEmpty()")).isGreaterThan(-1).isLessThan(list.indexOf("findAllActiveForExport"));
    }
}
