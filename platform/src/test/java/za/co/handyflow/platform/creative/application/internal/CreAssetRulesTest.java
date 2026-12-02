package za.co.handyflow.platform.creative.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CreAssetRulesTest {

    @Test @DisplayName("kind comes from the extension, case does not matter, anything else is null")
    void kind() {
        assertThat(CreAssetRules.kind("logo.PNG")).isEqualTo("IMAGE");
        assertThat(CreAssetRules.kind("a.b.jpeg")).isEqualTo("IMAGE");
        assertThat(CreAssetRules.kind("reel.mov")).isEqualTo("VIDEO");
        assertThat(CreAssetRules.kind("brief.pdf")).isEqualTo("DOCUMENT");
        assertThat(CreAssetRules.kind("run.exe")).isNull();
        assertThat(CreAssetRules.kind("noextension")).isNull();
        assertThat(CreAssetRules.kind("trailingdot.")).isNull();
        assertThat(CreAssetRules.kind(null)).isNull();
    }

    @Test @DisplayName("a new version must be the same kind as the asset")
    void sameKind() {
        assertThat(CreAssetRules.sameKind("IMAGE", "v2.webp")).isTrue();
        assertThat(CreAssetRules.sameKind("IMAGE", "v2.pdf")).isFalse();
        assertThat(CreAssetRules.sameKind("VIDEO", "v2.exe")).isFalse();
        assertThat(CreAssetRules.sameKind(null, "v2.png")).isFalse();
    }

    @Test @DisplayName("tags are lower-cased, spaces become dashes, blanks and repeats are dropped")
    void tags() {
        assertThat(CreAssetRules.normaliseTags(Arrays.asList(" Summer  Sale ", "LOGO", "logo", "", null, "a_b-c")))
                .containsExactly("summer-sale", "logo", "a_b-c");
        assertThat(CreAssetRules.normaliseTags(null)).isEmpty();
        assertThat(CreAssetRules.joinTags(List.of("a", "b"))).isEqualTo("a,b");
        assertThat(CreAssetRules.joinTags(List.of())).isNull();
        assertThat(CreAssetRules.splitTags("a,b")).containsExactly("a", "b");
        assertThat(CreAssetRules.splitTags(null)).isEmpty();
    }

    @Test @DisplayName("an invalid, too long or too many tags give null")
    void badTags() {
        assertThat(CreAssetRules.normaliseTags(List.of("bad!tag"))).isNull();
        assertThat(CreAssetRules.normaliseTags(List.of("x".repeat(31)))).isNull();
        assertThat(CreAssetRules.normaliseTags(List.of("x".repeat(30)))).hasSize(1);
        List<String> eleven = new ArrayList<>();
        for (int i = 0; i < 11; i++) eleven.add("t" + i);
        assertThat(CreAssetRules.normaliseTags(eleven)).isNull();
        assertThat(CreAssetRules.normaliseTags(eleven.subList(0, 10))).hasSize(10);
    }

    @Test @DisplayName("search matches name, description or tags, ignoring case; blank matches all")
    void search() {
        assertThat(CreAssetRules.matches(null, "Logo", null, null)).isTrue();
        assertThat(CreAssetRules.matches(" ", "Logo", null, null)).isTrue();
        assertThat(CreAssetRules.matches("logo", "Main LOGO", null, null)).isTrue();
        assertThat(CreAssetRules.matches("summer", "x", "Summer sale banner", null)).isTrue();
        assertThat(CreAssetRules.matches("sale", "x", null, "summer-sale,web")).isTrue();
        assertThat(CreAssetRules.matches("winter", "x", "y", "z")).isFalse();
    }
}
