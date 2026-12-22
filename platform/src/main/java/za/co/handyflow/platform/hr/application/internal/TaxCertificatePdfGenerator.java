package za.co.handyflow.platform.hr.application.internal;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.hr.dto.TaxCertificateDtos.Certificate;
import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.shared.document.DocumentRenderer;
import za.co.handyflow.platform.shared.document.HtmlPdfDocumentRenderer;

import java.util.List;
import java.util.Map;

/** The IRP5 / IT3(a) PDF for an employee, printed through the shared HTML renderer. The layout is {@link TaxCertificateDocument}. */
@Component
public class TaxCertificatePdfGenerator {

    private final DocumentRenderer renderer;

    @Autowired
    public TaxCertificatePdfGenerator(DocumentRenderer renderer) {
        this.renderer = renderer;
    }

    /** For tests and tools outside Spring: prints with the standard renderer. */
    public TaxCertificatePdfGenerator() {
        this(new HtmlPdfDocumentRenderer());
    }

    /** Which block of the certificate a code belongs to. */
    static String section(String code) {
        return TaxCertificateDocument.section(code);
    }

    /** With the tenant's colour, logo and full employer block. */
    public byte[] generate(Certificate c, DocumentBranding brand, HrDocumentKit.Employer employer) {
        try {
            return renderer.pdf("hr-document", Map.of("html", TaxCertificateDocument.html(c, brand, employer)));
        } catch (RuntimeException e) {
            throw new IllegalStateException("The certificate PDF could not be made: " + e.getMessage(), e);
        }
    }

    /** With only the employer's name and PAYE reference, in the default colour. */
    public byte[] generate(Certificate c, String employerName, String employerPayeReference) {
        String name = employerName == null || employerName.isBlank() ? "Employer" : employerName;
        return generate(c, DocumentBranding.of(name, null, null, null, true),
                new HrDocumentKit.Employer(name, List.of(), null, employerPayeReference, null, null));
    }
}
