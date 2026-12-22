package za.co.handyflow.platform.hr.application.internal;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.hr.domain.model.LetterheadRules.Letterhead;
import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.shared.document.DocumentRenderer;
import za.co.handyflow.platform.shared.document.HtmlPdfDocumentRenderer;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;

/**
 * Prints an HR letter through the shared HTML renderer. The layout is {@link LetterDocument}: letterhead, reference block, addressee,
 * subject, body, signature block and, when asked for, the employee's receipt acknowledgement.
 */
@Component
public class LetterPdfGenerator {

    private final DocumentRenderer renderer;

    @Autowired
    public LetterPdfGenerator(DocumentRenderer renderer) {
        this.renderer = renderer;
    }

    /** For tests and tools outside Spring: prints with the standard renderer. */
    public LetterPdfGenerator() {
        this(new HtmlPdfDocumentRenderer());
    }

    /** The full letter, with the tenant's colour and logo. */
    public byte[] generate(DocumentBranding brand, HrDocumentKit.Employer employer, LetterDocument.Print letter) {
        try {
            return renderer.pdf("hr-document", Map.of("html", LetterDocument.html(letter, brand, employer)));
        } catch (RuntimeException e) {
            throw new IllegalStateException("The letter could not be made into a PDF: " + e.getMessage(), e);
        }
    }

    /** A letter with only the company's name at the top. */
    public byte[] generate(String companyName, String number, LocalDate issuedOn, String subject, String body) {
        return generate(Letterhead.plain(companyName), number, issuedOn, subject, body);
    }

    /** A letter from a letterhead alone, in the default colour, with no addressee or signatory. */
    public byte[] generate(Letterhead head, String number, LocalDate issuedOn, String subject, String body) {
        String logo = head.hasLogo() ? "data:image/png;base64," + Base64.getEncoder().encodeToString(head.logo()) : null;
        DocumentBranding brand = DocumentBranding.of(head.name(), null, logo, null, true);
        List<String> address = new ArrayList<>();
        String contact = null;
        // The letterhead's lines are address, then contact, then VAT; a VAT number does not belong on an HR letter.
        for (String line : head.lines()) {
            if (line.startsWith("VAT")) continue;
            if (line.startsWith("Tel ") || line.contains("@")) contact = line; else address.add(line);
        }
        HrDocumentKit.Employer employer = new HrDocumentKit.Employer(head.name(), address, contact, null, null, null);
        return generate(brand, employer, new LetterDocument.Print(number, issuedOn, subject, body, null, null, null, false, null, null, false, "ISSUED"));
    }
}
