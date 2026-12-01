package za.co.handyflow.platform.crm;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.crm.application.internal.TagRules;

class TagRulesTest {
    @Test void tagsAreTrimmedLowerCasedAndSpacesCollapsed() {
        assertThat(TagRules.clean("  Key   Account ")).isEqualTo("key account");
        assertThat(TagRules.clean("R&D")).isEqualTo("r&d");
        assertThat(TagRules.clean("Café-2026")).isEqualTo("café-2026");
    }

    @Test void badTagsAreRefusedWithAPlainMessage() {
        for (String bad : new String[]{null, "", "   ", "x".repeat(51), "a/b", "a.b", "<script>", "tag;drop"}) assertThat(TagRules.isValid(bad)).as(String.valueOf(bad)).isFalse();
        try { TagRules.clean("x".repeat(51)); assertThat(false).isTrue(); } catch (IllegalArgumentException e) { assertThat(e.getMessage()).contains("at most 50"); }
        assertThat(TagRules.isValid("x".repeat(50))).isTrue();
    }

    @Test void customerUsesTheRuleAndTheAccountTagListIsTenantScoped() throws Exception {
        Path m = Path.of("src/main/java/za/co/handyflow/platform/crm");
        String c = Files.readString(m.resolve("domain/model/Customer.java"));
        assertThat(c.substring(c.indexOf("public void addTag("), c.indexOf("public void removeTag("))).contains("TagRules.clean(tag)");
        String repo = Files.readString(m.resolve("domain/repository/CustomerRepository.java"));
        int i = repo.indexOf("findTagUsage");
        String q = repo.substring(repo.lastIndexOf("@Query", i), i);
        assertThat(q).contains("c.tenant_id = :#{#tenantId.value}").contains("c.deleted_at IS NULL").contains("LIMIT 200");
        assertThat(Files.readString(m.resolve("api/CustomerController.java"))).contains("@GetMapping(\"/tags\")").contains("tagUsage(");
    }
}
