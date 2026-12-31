package za.co.handyflow.platform.shared.document;

import java.util.ArrayList;
import java.util.List;

/**
 * A business document described as a heading and a list of blocks, printed by the one shared template {@code documents/record-document.html}.
 * For documents that are a record of facts (a statement, a claim record, a data export, an event ticket). Everything is finished text: the
 * template places it and never calculates or formats. Nothing here knows a PDF library.
 */
public record RecordDocument(String title, DocumentBranding brand, Head head, List<Block> blocks, String footer, boolean pageNumbers, Paper paper) {

    public static final String TEMPLATE = "record-document";

    public enum Paper { A4, A5 }

    /** What a word or line means, which decides its colour. The wording always says it as well, so nothing depends on colour alone. */
    public enum Tone { PLAIN, MUTED, STRONG, GOOD, WARN, BAD }

    public RecordDocument {
        blocks = blocks == null ? List.of() : List.copyOf(blocks);
        footer = footer == null ? "" : footer.trim();
        if (paper == null) paper = Paper.A4;
    }

    /** The template's view: what {@link DocumentRenderer#pdf} needs. */
    public java.util.Map<String, Object> model() {
        return java.util.Map.of("doc", this, "brand", brand);
    }

    public boolean small() { return paper == Paper.A5; }

    /**
     * The top of page one. {@code onColour}: white on the accent colour. {@code above} is small text over the title, {@code name} the business
     * whose document it is (with its logo when it has one), {@code title} the document's name, {@code lines} what stands under it.
     */
    public record Head(boolean onColour, String above, String name, String title, List<String> lines) {
        public Head { lines = lines == null ? List.of() : List.copyOf(lines); }

        /** Business (logo and name, then its lines) on the left, the document's name on the right. */
        public static Head letterhead(String name, List<String> lines, String title) { return new Head(false, null, name, title, lines); }

        /** The document's name with lines under it, no letterhead. */
        public static Head titled(String above, String title, List<String> lines) { return new Head(false, above, null, title, lines); }

        public static Head banded(String title, List<String> lines) { return new Head(true, null, null, title, lines); }

        public boolean hasName() { return name != null; }
        public boolean hasTitle() { return title != null && !title.isBlank(); }
        public boolean hasAbove() { return above != null && !above.isBlank(); }
    }

    public sealed interface Block permits Section, Text, Pairs, Facts, Table, Amount, Totals, Notice, Code, Signature, Rule, Gap {
        /** The name the template chooses by. */
        String kind();
    }

    /** level 1 is the document's own title, 2 a section, 3 a sub-section. Never left alone at the foot of a page. */
    public record Section(int level, String text) implements Block { public String kind() { return "section"; } }

    /** A paragraph; line breaks in it are kept. */
    public record Text(String text, Tone tone, boolean small, boolean centred) implements Block {
        public static Text of(String text) { return new Text(text, Tone.PLAIN, false, false); }
        public static Text note(String text) { return new Text(text, Tone.MUTED, true, false); }
        public static Text closing(String text) { return new Text(text, Tone.MUTED, true, true); }
        public String kind() { return "text"; }
        public String css() { return tone.name().toLowerCase(java.util.Locale.ROOT); }
    }

    /** Label and value rows. {@code lined}: a rule under each. {@code valuesRight}: figures. */
    public record Pairs(List<DocumentParts.Row> rows, boolean lined, boolean valuesRight) implements Block {
        public Pairs { rows = List.copyOf(rows); }
        public String kind() { return "pairs"; }
    }

    /** Short lines set in two columns, left then right, row by row. */
    public record Facts(List<Fact> facts) implements Block {
        public Facts { facts = List.copyOf(facts); }
        public String kind() { return "facts"; }
        /** The facts two by two; a missing right-hand one is null. */
        public List<Fact[]> pairs() {
            List<Fact[]> out = new ArrayList<>();
            for (int i = 0; i < facts.size(); i += 2) out.add(new Fact[]{facts.get(i), i + 1 < facts.size() ? facts.get(i + 1) : null});
            return out;
        }
    }

    /** {@code label} above the value when given (a ticket); otherwise one line of text. */
    public record Fact(String label, String text, boolean strong) {
        public static Fact of(String text) { return new Fact(null, text, false); }
        public static Fact strong(String text) { return new Fact(null, text, true); }
        public static Fact labelled(String label, String text) { return new Fact(label, text, false); }
    }

    /** {@code width} is a share of the table's width. */
    public record Column(String label, double width, boolean right) {}

    public record Cell(String text, Tone tone) {
        public static Cell of(String text) { return new Cell(text, Tone.PLAIN); }
        public static Cell strong(String text) { return new Cell(text, Tone.STRONG); }
        public String css() { return tone.name().toLowerCase(java.util.Locale.ROOT); }
    }

    /** The heading row repeats on every page and a row is never cut in two. {@code empty} is printed when there are no rows. */
    public record Table(List<Column> columns, List<List<Cell>> rows, List<Cell> total, String empty) implements Block {
        public Table {
            columns = List.copyOf(columns);
            rows = rows == null ? List.of() : List.copyOf(rows);
            double sum = columns.stream().mapToDouble(Column::width).sum();
            columns = columns.stream().map(c -> new Column(c.label(), Math.round(c.width() / sum * 10000) / 100.0, c.right())).toList();
        }
        public String kind() { return "table"; }
        public boolean hasTotal() { return total != null && !total.isEmpty(); }
        public boolean isBlank() { return rows.isEmpty() && empty != null; }
    }

    /** One figure that matters most, in a tinted box. */
    public record Amount(String label, String value) implements Block { public String kind() { return "amount"; } }

    /** Totals on the right-hand side; the last row is the result when {@code lastIsResult}. */
    public record Totals(List<DocumentParts.Row> rows, boolean lastIsResult) implements Block {
        public Totals { rows = List.copyOf(rows); }
        public String kind() { return "totals"; }
    }

    /** A boxed line, for example "figures are not final". */
    public record Notice(String text, Tone tone) implements Block {
        public String kind() { return "notice"; }
        public String css() { return tone.name().toLowerCase(java.util.Locale.ROOT); }
    }

    /** A picture of a code to scan (a data URI) with a line under it. */
    public record Code(String imageDataUri, String caption) implements Block { public String kind() { return "code"; } }

    /** Kept in one piece. {@code image} is a picture of a signature (a data URI) or null: a space to sign. */
    public record Signature(String closing, String name, String line, String image) implements Block {
        public String kind() { return "signature"; }
        public boolean hasClosing() { return closing != null && !closing.isBlank(); }
        public boolean hasLine() { return line != null && !line.isBlank(); }
        public boolean hasImage() { return image != null; }
    }

    public record Rule() implements Block { public String kind() { return "rule"; } }

    public record Gap(int points) implements Block { public String kind() { return "gap"; } }
}
