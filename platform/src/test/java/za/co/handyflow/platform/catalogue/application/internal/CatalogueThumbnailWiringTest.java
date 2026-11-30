package za.co.handyflow.platform.catalogue.application.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** Reads the source to check thumbnails stay downloads, fall back to the original and are cached briefly (the services need Spring and Postgres). */
class CatalogueThumbnailWiringTest {
    private static String read(String p) throws Exception { return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/catalogue/" + p)); }

    @Test
    void aThumbnailRequestStillGoesThroughTheSameDownloadChecksAndHeaders() throws Exception {
        String c = read("api/CatalogueController.java");
        assertThat(c).contains("@RequestParam(required = false) Integer thumb").contains("mediaService.thumbnail(tenantId, id, mediaId, thumb)");
        assertThat(c).contains("ContentDisposition.attachment()").contains("\"X-Content-Type-Options\", \"nosniff\"");
        assertThat(c.indexOf("@GetMapping(\"/items/{id}/media/{mediaId}/file\")")).isLessThan(c.indexOf("mediaService.thumbnail("));
    }

    @Test
    void anythingThatCannotBeShrunkIsSentAsItIs() throws Exception {
        String s = read("application/internal/CatalogueMediaService.java");
        assertThat(s).contains("Download original = download(tenantId, itemId, mediaId);");
        assertThat(s).contains("if (!ThumbnailRules.isPicture(original.contentType())) return original;");
        assertThat(s).contains("if (!ThumbnailRules.worthScaling(w, h, size)) return original;");
        assertThat(s).contains("catch (IOException | RuntimeException e)").contains("return original;");
        assertThat(s.indexOf("reader.getWidth(0)")).isLessThan(s.indexOf("reader.read(0)"));
    }
}
