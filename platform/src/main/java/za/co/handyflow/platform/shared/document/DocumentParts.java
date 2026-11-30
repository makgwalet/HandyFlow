package za.co.handyflow.platform.shared.document;

import java.util.List;

/**
 * The small building blocks every document template is made of. Everything is already formatted
 * text, so a template only places it; it never does arithmetic or formatting of its own.
 */
public final class DocumentParts {

    private DocumentParts() {}

    /** A business or person on a document: a bold name, then address and contact lines, then a tax line. */
    public record Party(String name, List<String> lines, String taxLine) {
        public boolean hasTaxLine() { return taxLine != null && !taxLine.isBlank(); }
    }

    /** A label and a value: a totals row, a bank detail, a meta field. */
    public record Row(String label, String value) {}

    /** One line of a table of items; {@code sub} is optional small text under the description. */
    public record Line(String description, String sub, String unit, String qty,
                       String unitPrice, String vat, String amount) {
        public boolean hasSub() { return sub != null && !sub.isBlank(); }
    }
}
