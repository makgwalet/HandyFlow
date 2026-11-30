package za.co.handyflow.platform.shared.document;

import java.util.Map;

/**
 * Turns a named HTML template and a view model into a PDF (or the same HTML, for the web preview).
 * Templates live under {@code resources/documents/} and are written as table layout with CSS 2.1,
 * so what the preview shows is what the PDF prints.
 *
 * <p>Callers depend on this interface only; the engine behind it (Thymeleaf and OpenHTMLtoPDF)
 * can change without touching a document service.
 */
public interface DocumentRenderer {

    /** The rendered, well-formed HTML for the template. */
    String html(String template, Map<String, Object> model);

    /** The template rendered to an A4 PDF. */
    byte[] pdf(String template, Map<String, Object> model);
}
