package za.co.handyflow.platform.shared.document;

import com.openhtmltopdf.outputdevice.helper.BaseRendererBuilder;
import com.openhtmltopdf.pdfboxout.PdfRendererBuilder;
import org.jsoup.Jsoup;
import org.jsoup.helper.W3CDom;
import org.springframework.stereotype.Component;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Thymeleaf fills the template (text is escaped, so tenant-supplied words cannot inject markup),
 * jsoup turns the result into a well-formed DOM, and OpenHTMLtoPDF prints it.
 *
 * <p>No network is used: images are inline data URIs and fonts come from the classpath.
 */
@Component
public class HtmlPdfDocumentRenderer implements DocumentRenderer {

    /**
     * Fonts embedded in every PDF: family, weight, style, classpath file. All Liberation fonts (SIL Open Font Licence 1.1,
     * metric-compatible with Arial, Times New Roman and Courier New). Sans is the default; serif and mono are there for
     * documents that ask for them (contract terms, fingerprints). Italic files exist so emphasis is never faked.
     */
    private record FontFile(String family, int weight, BaseRendererBuilder.FontStyle style, String path) {}

    private static final java.util.List<FontFile> FONTS = java.util.List.of(
            new FontFile("Liberation Sans", 400, BaseRendererBuilder.FontStyle.NORMAL, "/fonts/LiberationSans-Regular.ttf"),
            new FontFile("Liberation Sans", 700, BaseRendererBuilder.FontStyle.NORMAL, "/fonts/LiberationSans-Bold.ttf"),
            new FontFile("Liberation Sans", 400, BaseRendererBuilder.FontStyle.ITALIC, "/fonts/LiberationSans-Italic.ttf"),
            new FontFile("Liberation Sans", 700, BaseRendererBuilder.FontStyle.ITALIC, "/fonts/LiberationSans-BoldItalic.ttf"),
            new FontFile("Liberation Serif", 400, BaseRendererBuilder.FontStyle.NORMAL, "/fonts/LiberationSerif-Regular.ttf"),
            new FontFile("Liberation Serif", 700, BaseRendererBuilder.FontStyle.NORMAL, "/fonts/LiberationSerif-Bold.ttf"),
            new FontFile("Liberation Serif", 400, BaseRendererBuilder.FontStyle.ITALIC, "/fonts/LiberationSerif-Italic.ttf"),
            new FontFile("Liberation Serif", 700, BaseRendererBuilder.FontStyle.ITALIC, "/fonts/LiberationSerif-BoldItalic.ttf"),
            new FontFile("Liberation Mono", 400, BaseRendererBuilder.FontStyle.NORMAL, "/fonts/LiberationMono-Regular.ttf"),
            new FontFile("Liberation Mono", 700, BaseRendererBuilder.FontStyle.NORMAL, "/fonts/LiberationMono-Bold.ttf"));

    private final TemplateEngine engine;

    public HtmlPdfDocumentRenderer() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("documents/");
        resolver.setSuffix(".html");
        resolver.setTemplateMode(TemplateMode.HTML);
        resolver.setCharacterEncoding("UTF-8");
        resolver.setCacheable(true);
        engine = new TemplateEngine();
        engine.setTemplateResolver(resolver);
    }

    @Override
    public String html(String template, Map<String, Object> model) {
        try {
            return engine.process(template, new Context(Locale.ENGLISH, model));
        } catch (RuntimeException e) {
            throw new DocumentRenderException("Could not render template " + template, e);
        }
    }

    @Override
    public byte[] pdf(String template, Map<String, Object> model) {
        try {
            return print(html(template, model));
        } catch (DocumentRenderException e) {
            throw new DocumentRenderException("Could not print template " + template + " to PDF", e);
        }
    }

    /**
     * Prints finished HTML that a module built itself (every value already escaped, any rich text already sanitised).
     * Same engine, fonts and no-network rule as {@link #pdf}. Used where a document is assembled in code rather than from a
     * Thymeleaf template, such as contracts.
     */
    public byte[] print(String html) {
        try {
            org.jsoup.nodes.Document parsed = Jsoup.parse(html);
            org.w3c.dom.Document dom = new W3CDom().fromJsoup(parsed);

            PdfRendererBuilder builder = new PdfRendererBuilder();
            builder.useFastMode();
            for (FontFile f : FONTS) builder.useFont(() -> font(f.path()), f.family(), f.weight(), f.style(), true);
            builder.withW3cDocument(dom, "classpath:/documents/");

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            builder.toStream(out);
            builder.run();
            return out.toByteArray();
        } catch (Exception e) {
            throw new DocumentRenderException("Could not print the document to PDF", e);
        }
    }

    private static InputStream font(String path) {
        return Objects.requireNonNull(HtmlPdfDocumentRenderer.class.getResourceAsStream(path), "missing font " + path);
    }
}
