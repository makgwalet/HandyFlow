package za.co.handyflow.platform.crm;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.crm.application.internal.DuplicateMatcher;
import za.co.handyflow.platform.crm.application.internal.DuplicateMatcher.Candidate;

class DuplicateScaleTest {
    private static Candidate c(String name) { return new Candidate(UUID.randomUUID(), name, null, null); }
    private static boolean closeEnough(String a, String b) { return Math.abs(a.length() - b.length()) <= 1 && a.substring(0, 5).equals(b.substring(0, 5)); }

    @Test void fuzzyCheckStillWorksForAVeryLargeTenant() {
        List<Candidate> all = new ArrayList<>();
        for (int i = 0; i < 6000; i++) all.add(c(String.format("%c%c unique firm %05d", 'a' + (i / 26 % 26), 'a' + (i % 26), i)));
        Candidate a = c("Kgosana Plumbing"), b = c("Kgosana Plumbin");
        all.add(a); all.add(b);
        var groups = DuplicateMatcher.find(all, Set.of(), DuplicateScaleTest::closeEnough);
        assertThat(groups.stream().anyMatch(g -> g.ids().contains(a.id()) && g.ids().contains(b.id()) && g.reasons().contains(DuplicateMatcher.SIMILAR_NAME))).isTrue();
    }

    @Test void oneHugeSameStartBucketIsSkippedNotQuadratic() {
        List<Candidate> all = new ArrayList<>();
        for (int i = 0; i < DuplicateMatcher.MAX_FUZZY_BUCKET + 10; i++) all.add(c("Acme branch number " + i));
        long t = System.nanoTime();
        DuplicateMatcher.find(all, Set.of(), (x, y) -> { throw new AssertionError("fuzzy compare ran on a skipped bucket"); });
        assertThat((System.nanoTime() - t) / 1_000_000).isLessThan(5000);
    }

    @Test void scanReadsLightRowsAndLoadsOnlyGroupMembers() throws Exception {
        String s = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/crm/application/internal/CustomerDuplicateService.java"));
        assertThat(s).contains("findDuplicateCandidates(").contains("customerRepository.findAllById(inGroups)").doesNotContain("findAllActive(").contains("SCAN_LIMIT = 50_000");
        String repo = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/crm/domain/repository/CustomerRepository.java"));
        int i = repo.indexOf("findDuplicateCandidates");
        assertThat(repo.substring(repo.lastIndexOf("@Query", i), i)).contains("c.tenantId = :tenantId").contains("c.deletedAt IS NULL");
    }
}
