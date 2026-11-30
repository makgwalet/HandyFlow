package za.co.handyflow.platform.invoicing.api;

import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.nio.charset.StandardCharsets;

/**
 * A document page returned as HTML for the app's preview pane. Served with a locked-down policy: no scripts, no outside requests, only
 * the page's own styles and embedded images, and never shown by a browser as a page of its own origin's content.
 */
final class DocumentHtmlResponse {

    static final String POLICY = "default-src 'none'; img-src data:; style-src 'unsafe-inline'; font-src data:; base-uri 'none'; form-action 'none'";

    private DocumentHtmlResponse() {}

    static ResponseEntity<String> of(String html) {
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "html", StandardCharsets.UTF_8))
                .cacheControl(CacheControl.noStore())
                .header("Content-Security-Policy", POLICY)
                .header("X-Content-Type-Options", "nosniff")
                .body(html);
    }
}
