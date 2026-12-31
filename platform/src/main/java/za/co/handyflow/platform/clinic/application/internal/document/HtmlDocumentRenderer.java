package za.co.handyflow.platform.clinic.application.internal.document;

import org.springframework.stereotype.Component;
import za.co.handyflow.platform.clinic.application.internal.document.DocumentModel.*;
import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.shared.document.DocumentParts.Row;
import za.co.handyflow.platform.shared.document.RecordDocument;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import static za.co.handyflow.platform.clinic.application.internal.document.DocumentModelRules.clean;
import static za.co.handyflow.platform.clinic.application.internal.document.DocumentModelRules.orDash;

/** Clinical documents on the platform's shared template and engine (CLINIC-DEC-023). It places the model's words and adds none. */
@Component
public class HtmlDocumentRenderer implements DocumentRenderer {

    private final za.co.handyflow.platform.shared.document.DocumentRenderer printer;

    public HtmlDocumentRenderer(za.co.handyflow.platform.shared.document.DocumentRenderer printer) { this.printer = printer; }

    @Override public String name() { return "openhtmltopdf-1.1.37/record-1"; }

    @Override
    public byte[] render(DocumentModel m) {
        List<String> problems = DocumentModelRules.problems(m);
        if (!problems.isEmpty()) throw new IllegalArgumentException("The document cannot be made: " + String.join("; ", problems));
        return printer.pdf(RecordDocument.TEMPLATE, page(m).model());
    }

    static RecordDocument page(DocumentModel m) {
        Letterhead lh = m.letterhead();
        String name = lh == null ? "" : clean(lh.name());
        List<String> lines = lh == null ? List.of() : lh.lines().stream().map(DocumentModelRules::clean).filter(l -> !l.isEmpty()).toList();
        DocumentBranding brand = DocumentBranding.of(name, "TEAL", lh == null ? null : picture(lh.logo()), null, false);
        boolean head = !name.isEmpty() || !lines.isEmpty() || brand.hasLogo();
        List<RecordDocument.Block> out = new ArrayList<>();
        for (Block b : m.blocks()) add(out, b);
        return new RecordDocument(clean(m.title()), brand, head ? RecordDocument.Head.letterhead(name, lines, null) : null, out, clean(m.footerText()), m.pageNumbers(), RecordDocument.Paper.A4);
    }

    private static void add(List<RecordDocument.Block> out, Block b) {
        switch (b) {
            case Heading h -> out.add(new RecordDocument.Section(h.level(), clean(h.text())));
            case TextBlock t -> {
                for (String para : clean(t.text()).split("\\R\\s*\\R"))
                    out.add(new RecordDocument.Text(para.trim(), t.muted() ? RecordDocument.Tone.MUTED : t.bold() ? RecordDocument.Tone.STRONG : RecordDocument.Tone.PLAIN, false, false));
            }
            case KeyValues kv -> out.add(new RecordDocument.Pairs(kv.pairs().stream().map(p -> new Row(clean(p[0]), orDash(p[1]))).toList(), false, false));
            case Grid g -> {
                List<RecordDocument.Column> columns = new ArrayList<>();
                for (int i = 0; i < g.header().size(); i++) columns.add(new RecordDocument.Column(clean(g.header().get(i)), g.weights().get(i), false));
                out.add(new RecordDocument.Table(columns, g.rows().stream().map(r -> r.stream().map(c -> RecordDocument.Cell.of(orDash(c))).toList()).toList(), null, null));
            }
            case Rule r -> out.add(new RecordDocument.Rule());
            case Spacer s -> out.add(new RecordDocument.Gap(s.points()));
            case Signature s -> out.add(new RecordDocument.Signature(clean(s.closing()), clean(s.signerName()), clean(s.signerLine()), DocumentBranding.of(null, null, picture(s.image()), null, false).logoDataUri()));
        }
    }

    /** Picture bytes as a data URI; {@link DocumentBranding} then accepts it only when the bytes really are a PNG, JPEG or GIF. */
    private static String picture(byte[] bytes) {
        return bytes == null || bytes.length == 0 ? null : "data:image/png;base64," + Base64.getEncoder().encodeToString(bytes);
    }
}
