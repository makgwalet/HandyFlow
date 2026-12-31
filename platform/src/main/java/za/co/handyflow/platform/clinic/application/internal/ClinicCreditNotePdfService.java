package za.co.handyflow.platform.clinic.application.internal;

import com.itextpdf.io.font.constants.StandardFonts;
import com.itextpdf.kernel.colors.DeviceRgb;
import com.itextpdf.kernel.font.PdfFont;
import com.itextpdf.kernel.font.PdfFontFactory;
import com.itextpdf.kernel.geom.PageSize;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfWriter;
import com.itextpdf.layout.Document;
import com.itextpdf.layout.borders.Border;
import com.itextpdf.layout.element.Cell;
import com.itextpdf.layout.element.IBlockElement;
import com.itextpdf.layout.element.Paragraph;
import com.itextpdf.layout.element.Table;
import com.itextpdf.layout.properties.TextAlignment;
import com.itextpdf.layout.properties.UnitValue;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.clinic.domain.model.ClinicClaim;
import za.co.handyflow.platform.clinic.domain.model.ClinicPatient;
import za.co.handyflow.platform.clinic.domain.repository.ClinicClaimRepository;
import za.co.handyflow.platform.clinic.domain.repository.ClinicPatientRepository;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.io.ByteArrayOutputStream;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

/**
 * The patient's credit note as a one-page PDF (patch 1009). Practice name, number, date, patient, the visit and the amount credited.
 * It says nothing about tax or the law, and the reason given when it was issued is internal and is not printed. Helvetica only, like the
 * patient invoice.
 */
@Service
@RequiredArgsConstructor
public class ClinicCreditNotePdfService {

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("d MMMM yyyy");
    private static final DeviceRgb TEAL = new DeviceRgb(0x0D, 0x94, 0x88);
    private static final DeviceRgb GRAY = new DeviceRgb(0x64, 0x74, 0x8B);

    private final ClinicCreditNoteService creditNotes;
    private final ClinicClaimRepository claimRepo;
    private final ClinicPatientRepository patientRepo;
    private final TenantFacade tenantFacade;
    private final za.co.handyflow.platform.shared.document.ApprovedLook look;
    private final za.co.handyflow.platform.shared.document.DocumentRenderer printer;

    @Transactional(readOnly = true)
    public byte[] generate(TenantId tenantId, UUID patientId, UUID creditNoteId) {
        ClinicCreditNoteService.CreditNote note = creditNotes.get(tenantId, creditNoteId);
        // The address names the patient, so a note of another patient is "not found" and the read is logged against the right patient.
        if (!note.patientId().equals(patientId)) throw new ResourceNotFoundException("Credit note", creditNoteId.toString());
        ClinicPatient patient = patientRepo.findActiveById(tenantId, note.patientId())
                .orElseThrow(() -> new ResourceNotFoundException("Patient", note.patientId().toString()));
        ClinicClaim claim = claimRepo.findActiveById(tenantId, note.claimId())
                .orElseThrow(() -> new ResourceNotFoundException("Visit", note.claimId().toString()));
        TenantDetails tenant = tenantFacade.findTenantDetails(tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Tenant", tenantId.toString()));
        if (look.isNew(za.co.handyflow.platform.shared.document.PrintedDocument.CLINIC_CREDIT_NOTE)) {
            return printer.pdf(za.co.handyflow.platform.shared.document.RecordDocument.TEMPLATE, ClinicRecordPages.creditNote(ClinicRecordPages.brand(tenant, tenantFacade.findBrandColor(tenantId).orElse(null)), tenant.companyName(), note, patient, claim).model());
        }
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            PdfDocument pdf = new PdfDocument(new PdfWriter(out));
            Document doc = new Document(pdf, PageSize.A4);
            doc.setMargins(36, 40, 36, 40);
            PdfFont regular = PdfFontFactory.createFont(StandardFonts.HELVETICA);
            PdfFont bold = PdfFontFactory.createFont(StandardFonts.HELVETICA_BOLD);

            Table header = new Table(UnitValue.createPercentArray(new float[]{1, 1})).useAllAvailableWidth().setMarginBottom(16);
            header.addCell(cell(new Paragraph(tenant.companyName()).setFont(bold).setFontSize(14)));
            header.addCell(cell(new Paragraph("CREDIT NOTE").setFont(bold).setFontSize(20).setFontColor(TEAL).setTextAlignment(TextAlignment.RIGHT)));
            doc.add(header);

            Table info = new Table(UnitValue.createPercentArray(new float[]{1, 1})).useAllAvailableWidth().setMarginBottom(16);
            info.addCell(cell(new Paragraph("Patient: " + patient.getFullName()).setFont(regular).setFontSize(10)));
            info.addCell(cell(new Paragraph("Credit note no: " + note.label()).setFont(bold).setFontSize(10).setTextAlignment(TextAlignment.RIGHT)));
            info.addCell(cell(new Paragraph("Visit of: " + (claim.getCreatedAt() == null ? "" : claim.getCreatedAt().atZone(SAST).toLocalDate().format(DATE_FMT)))
                    .setFont(regular).setFontSize(10)));
            info.addCell(cell(new Paragraph("Date: " + note.issuedAt().atZone(SAST).toLocalDate().format(DATE_FMT)).setFont(regular).setFontSize(10).setTextAlignment(TextAlignment.RIGHT)));
            doc.add(info);

            doc.add(new Paragraph("Amount credited to your account for this visit").setFont(regular).setFontSize(10).setFontColor(GRAY));
            doc.add(new Paragraph("R " + String.format(java.util.Locale.US, "%,.2f", note.amount())).setFont(bold).setFontSize(22).setMarginBottom(16));
            doc.add(new Paragraph("This amount reduces what you owe the practice for the visit above.").setFont(regular).setFontSize(9).setFontColor(GRAY));
            doc.close();
            return out.toByteArray();
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Could not create the credit note PDF", e);
        }
    }

    private static Cell cell(IBlockElement e) { return new Cell().add(e).setBorder(Border.NO_BORDER); }
}
