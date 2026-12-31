package za.co.handyflow.platform.clinic.application.internal.document;

import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.document.ApprovedLook;
import za.co.handyflow.platform.shared.document.PrintedDocument;

import java.util.Map;

/**
 * Picks the old or the new look for each type of clinical document (setting {@code app.documents.new-look}). Without a type it is the old look.
 * The renderer's own name is stored with every issued document, so the register shows which one drew it.
 */
@Primary
@Component
public class ChosenDocumentRenderer implements DocumentRenderer {

    private static final Map<String, PrintedDocument> TYPES = Map.of(
            "SICK_NOTE", PrintedDocument.CLINIC_MEDICAL_CERTIFICATE, "REFERRAL", PrintedDocument.CLINIC_REFERRAL,
            "PRESCRIPTION", PrintedDocument.CLINIC_PRESCRIPTION, "MEDICAL_REPORT", PrintedDocument.CLINIC_VISIT_SUMMARY,
            "CONSENT_FORM", PrintedDocument.CLINIC_CONSENT_RECORD, "LETTER", PrintedDocument.CLINIC_LETTER);

    private final ITextDocumentRenderer old;
    private final HtmlDocumentRenderer neu;
    private final ApprovedLook look;

    public ChosenDocumentRenderer(ITextDocumentRenderer old, HtmlDocumentRenderer neu, ApprovedLook look) {
        this.old = old;
        this.neu = neu;
        this.look = look;
    }

    @Override
    public DocumentRenderer forType(String type) {
        PrintedDocument d = TYPES.get(type);
        if (d == null) throw new IllegalArgumentException("Not a clinical document type: " + type);
        return look.isNew(d) ? neu : old;
    }

    @Override public String name() { return old.name(); }

    @Override public byte[] render(DocumentModel model) { return old.render(model); }
}
