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

    private static final String REGULAR = "/fonts/LiberationSans-Regular.ttf";
    private static final String BOLD    = "/fonts/LiberationSans-Bold.ttf";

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
        String html = html(template, model);
        try {
            org.jsoup.nodes.Document parsed = Jsoup.parse(html);
            org.w3c.dom.Document dom = new W3CDom().fromJsoup(parsed);

            PdfRendererBuilder builder = new PdfRendererBuilder();
            builder.useFastMode();
            builder.useFont(() -> font(REGULAR), "Liberation Sans", 400, BaseRendererBuilder.FontStyle.NORMAL, true);
            builder.useFont(() -> font(BOLD),    "Liberation Sans", 700, BaseRendererBuilder.FontStyle.NORMAL, true);
            builder.withW3cDocument(dom, "classpath:/documents/");

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            builder.toStream(out);
            builder.run();
            return out.toByteArray();
        } catch (Exception e) {
            throw new DocumentRenderException("Could not print template " + template + " to PDF", e);
        }
    }

    private static InputStream font(String path) {
        return Objects.requireNonNull(HtmlPdfDocumentRenderer.class.getResourceAsStream(path), "missing font " + path);
    }
}
