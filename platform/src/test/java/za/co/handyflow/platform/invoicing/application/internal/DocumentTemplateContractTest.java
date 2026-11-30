package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.shared.document.DocumentParts;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A template can only call what its model offers. A typo in a template would otherwise show up as a
 * blank PDF at runtime; this reads every template and checks each accessor it uses exists.
 */
class DocumentTemplateContractTest {

    private static final String DIR = "src/main/resources/documents/";

    private static final Map<String, Class<?>> MODEL = Map.of(
            "invoice", InvoiceDocumentModel.class,
            "credit-note", CreditNoteDocumentModel.class,
            "quote", QuoteDocumentModel.class,
            "receipt", ReceiptDocumentModel.class,
            "statement", StatementDocumentModel.class);

    /** What each list accessor holds, so loop variables can be checked too. */
    private static final Map<String, Class<?>> ELEMENT = Map.ofEntries(
            Map.entry("lines", DocumentParts.Line.class),
            Map.entry("rows", DocumentParts.Row.class),
            Map.entry("totalRows", DocumentParts.Row.class),
            Map.entry("adjustmentRows", DocumentParts.Row.class),
            Map.entry("bankRows", DocumentParts.Row.class),
            Map.entry("detailRows", DocumentParts.Row.class),
            Map.entry("summaryRows", DocumentParts.Row.class),
            Map.entry("buckets", StatementDocumentModel.Bucket.class),
            Map.entry("entries", StatementDocumentModel.Entry.class),
            Map.entry("activity", StatementDocumentModel.Activity.class));

    private static boolean has(Class<?> c, String name) {
        return Arrays.stream(c.getMethods()).anyMatch(m -> m.getName().equals(name) && m.getParameterCount() == 0);
    }

    @Test void everyAccessorATemplateUsesExistsOnItsModel() throws IOException {
        for (var e : MODEL.entrySet()) {
            String html = Files.readString(Path.of(DIR + e.getKey() + ".html"));

            Matcher doc = Pattern.compile("\\bdoc\\.(\\w+)\\(\\)").matcher(html);
            while (doc.find()) assertTrue(has(e.getValue(), doc.group(1)), e.getKey() + ": doc." + doc.group(1) + "()");

            Matcher party = Pattern.compile("\\bdoc\\.(supplier|customer)\\(\\)\\.(\\w+)\\(\\)").matcher(html);
            while (party.find()) assertTrue(has(DocumentParts.Party.class, party.group(2)), e.getKey() + ": party." + party.group(2) + "()");

            Matcher brand = Pattern.compile("\\bbrand\\.(\\w+)\\(\\)").matcher(html);
            while (brand.find()) assertTrue(has(DocumentBranding.class, brand.group(1)), e.getKey() + ": brand." + brand.group(1) + "()");

            Matcher each = Pattern.compile("th:each=\"(\\w+) : \\$\\{doc\\.(\\w+)\\(\\)\\}\"").matcher(html);
            while (each.find()) {
                String var = each.group(1), source = each.group(2);
                Class<?> element = ELEMENT.get(source);
                if (element == null) { // a list of plain strings (address lines)
                    assertFalse(Pattern.compile("\\b" + var + "\\.\\w+\\(\\)").matcher(html).find(), e.getKey() + ": " + var);
                    continue;
                }
                Matcher use = Pattern.compile("\\b" + var + "\\.(\\w+)\\(\\)").matcher(html);
                while (use.find()) assertTrue(has(element, use.group(1)), e.getKey() + ": " + var + "." + use.group(1) + "()");
            }
        }
    }

    @Test void everyTemplateExistsAndUsesTheSharedStylesAndBranding() throws IOException {
        for (String name : MODEL.keySet()) {
            String html = Files.readString(Path.of(DIR + name + ".html"));
            assertTrue(html.contains("documents/fragments :: styles"), name);
            assertTrue(html.contains("brand.css()"), name);
            assertFalse(html.contains("th:utext=\"${doc"), name + " must not write model text unescaped");
            assertFalse(html.contains("[(${"), name);
        }
    }
}
