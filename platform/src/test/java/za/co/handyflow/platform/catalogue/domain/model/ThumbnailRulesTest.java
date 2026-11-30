package za.co.handyflow.platform.catalogue.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ThumbnailRulesTest {

    @Test
    void theSizeHasADefaultAndStaysInRange() {
        assertThat(ThumbnailRules.size(null)).isEqualTo(240);
        assertThat(ThumbnailRules.size(0)).isEqualTo(240);
        assertThat(ThumbnailRules.size(-5)).isEqualTo(240);
        assertThat(ThumbnailRules.size(10)).isEqualTo(32);
        assertThat(ThumbnailRules.size(192)).isEqualTo(192);
        assertThat(ThumbnailRules.size(5000)).isEqualTo(800);
    }

    @Test
    void aSmallPictureIsNeverEnlargedOrReEncoded() {
        assertThat(ThumbnailRules.worthScaling(200, 150, 240)).isFalse();
        assertThat(ThumbnailRules.worthScaling(240, 100, 240)).isFalse();
        assertThat(ThumbnailRules.worthScaling(241, 100, 240)).isTrue();
        assertThat(ThumbnailRules.worthScaling(0, 100, 240)).isFalse();
    }

    @Test
    void aHugePictureIsNotOpened() {
        assertThat(ThumbnailRules.worthScaling(8000, 5000, 240)).isTrue();
        assertThat(ThumbnailRules.worthScaling(20000, 20000, 240)).isFalse();
        assertThat(ThumbnailRules.worthScaling(Integer.MAX_VALUE, Integer.MAX_VALUE, 240)).isFalse();
    }

    @Test
    void theShapeIsKept() {
        assertThat(java.util.Arrays.toString(ThumbnailRules.scaled(4000, 3000, 400))).isEqualTo("[400, 300]");
        assertThat(java.util.Arrays.toString(ThumbnailRules.scaled(3000, 4000, 400))).isEqualTo("[300, 400]");
        assertThat(java.util.Arrays.toString(ThumbnailRules.scaled(10000, 10, 100))).isEqualTo("[100, 1]");
    }

    @Test
    void onlyPngAndJpegArePictures() {
        assertThat(ThumbnailRules.isPicture("image/png")).isTrue();
        assertThat(ThumbnailRules.isPicture("IMAGE/JPEG")).isTrue();
        assertThat(ThumbnailRules.isPicture("application/pdf")).isFalse();
        assertThat(ThumbnailRules.isPicture("image/svg+xml")).isFalse();
        assertThat(ThumbnailRules.format("image/png")).isEqualTo("png");
        assertThat(ThumbnailRules.format("image/jpeg")).isEqualTo("jpeg");
    }
}
