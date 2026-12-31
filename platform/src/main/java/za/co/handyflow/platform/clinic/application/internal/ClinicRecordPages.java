package za.co.handyflow.platform.clinic.application.internal;

import za.co.handyflow.platform.clinic.domain.model.ClinicClaim;
import za.co.handyflow.platform.clinic.domain.model.ClinicClaimLine;
import za.co.handyflow.platform.clinic.domain.model.ClinicLabResult;
import za.co.handyflow.platform.clinic.domain.model.ClinicPatient;
import za.co.handyflow.platform.clinic.domain.model.ClinicPractitioner;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.shared.document.DocumentParts.Row;
import za.co.handyflow.platform.shared.document.RecordDocument;
import za.co.handyflow.platform.shared.document.RecordDocument.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * What the clinic's account and laboratory papers say, for the shared template. Every word is the word of the earlier paper: a change of
 * wording here needs the owner's approval, and a practitioner's where it is clinical. Pure: no repository, no clock, no PDF library.
 */
final class ClinicRecordPages {

    private ClinicRecordPages() {}

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter SHORT = DateTimeFormatter.ofPattern("d MMM yy", Locale.ENGLISH);

    /** The practice's name, logo and chosen colour; the clinic's teal when it has not chosen one. */
    static DocumentBranding brand(TenantDetails t, String colour) {
        return DocumentBranding.of(t == null ? null : t.companyName(), colour == null ? "TEAL" : colour, t == null ? null : t.logoUrl(), null, false);
    }

    private static RecordDocument page(DocumentBranding brand, String company, String title, List<Block> blocks) {
        return new RecordDocument(title, brand, Head.letterhead(company, List.of(), title), blocks, "", true, Paper.A4);
    }

    static RecordDocument invoice(DocumentBranding brand, String company, ClinicClaim claim, ClinicPatient patient, ClinicPractitioner practitioner, LocalDate today) {
        List<Block> b = new ArrayList<>();
        List<Fact> info = new ArrayList<>(List.of(Fact.of("Patient: " + patient.getFullName()), Fact.of("Date: " + today.format(DATE)),
                Fact.of(patient.getIdNumber() != null ? "ID: " + patient.getIdNumber() : ""),
                Fact.of(practitioner != null ? "Practitioner: " + drName(practitioner.getFullName()) : "")));
        if (claim.getSchemeName() != null) info.add(Fact.of("Scheme: " + claim.getSchemeName()));
        b.add(new Facts(info));
        List<List<Cell>> rows = new ArrayList<>();
        for (ClinicClaimLine l : claim.getLines()) {
            rows.add(List.of(Cell.of(l.getDescription()), Cell.of(zar(l.getGrossAmount())), Cell.of(zar(l.getSchemePortion())), Cell.strong(zar(l.getPatientPortion()))));
        }
        b.add(new Table(List.of(new Column("Description", 3, false), new Column("Gross", 1, true), new Column("Scheme", 1, true), new Column("Patient", 1, true)), rows, null, null));
        b.add(new Totals(List.of(new Row("Gross amount", zar(claim.getGrossAmount())), new Row("Paid by scheme", zar(claim.getSchemePortion()))), false));
        b.add(new Amount("AMOUNT DUE FROM PATIENT", zar(claim.getPatientPortion())));
        b.add(Text.closing("This invoice reflects your portion after your medical aid scheme's contribution, if any."));
        return page(brand, company, "PATIENT INVOICE", b);
    }

    static RecordDocument claimRecord(DocumentBranding brand, String company, ClinicClaim claim, ClinicPatient patient, ClinicPractitioner practitioner) {
        List<Block> b = new ArrayList<>();
        b.add(Text.note("This is a record of what was submitted to the medical aid scheme, generated from the practice's own claim data — not a copy of the scheme's own acknowledgement."));
        List<Fact> info = new ArrayList<>(List.of(Fact.of("Patient: " + patient.getFullName()),
                Fact.of("Submitted: " + (claim.getSubmittedAt() != null ? claim.getSubmittedAt().atZone(SAST).toLocalDate().format(DATE) : "—")),
                Fact.of("Scheme: " + dash(claim.getSchemeName())), Fact.strong("Reference: " + dash(claim.getReferenceNumber())),
                Fact.of("Member number: " + dash(claim.getMemberNumber())), Fact.strong("Status: " + claim.getStatus())));
        if (claim.getDependentCode() != null) { info.add(Fact.of("Dependent code: " + claim.getDependentCode())); info.add(Fact.of("")); }
        if (practitioner != null) {
            info.add(Fact.of("Practitioner: " + drName(practitioner.getFullName())));
            if (practitioner.getHpcsaNumber() != null) info.add(Fact.of("HPCSA: " + practitioner.getHpcsaNumber()));
        }
        b.add(new Facts(info));
        if (claim.getRejectionReason() != null && !claim.getRejectionReason().isBlank()) b.add(new Notice("Rejection reason: " + claim.getRejectionReason(), Tone.BAD));
        b.add(new Section(2, "CLAIM LINES"));
        List<List<Cell>> rows = new ArrayList<>();
        for (ClinicClaimLine l : claim.getLines()) {
            String code = l.getTariffCode() != null ? l.getTariffCode() : dash(l.getNappiCode());
            rows.add(List.of(Cell.of(dash(l.getLineType())), Cell.of(code), Cell.of(dash(l.getIcd10Code())), Cell.of(l.getDescription() != null ? l.getDescription() : ""),
                    Cell.of(l.getQuantity() != null ? l.getQuantity().toPlainString() : "—"), Cell.of(zar(l.getUnitPrice())), Cell.strong(zar(l.getGrossAmount()))));
        }
        b.add(new Table(List.of(new Column("Type", 1.7, false), new Column("Tariff", 1, false), new Column("ICD-10", 1, false), new Column("Description", 3, false),
                new Column("Qty", 0.6, true), new Column("Unit price", 1.2, true), new Column("Gross", 1.2, true)), rows, null, null));
        b.add(new Totals(List.of(new Row("Gross amount", zar(claim.getGrossAmount())), new Row("Scheme portion", zar(claim.getSchemePortion())),
                new Row("Patient portion", zar(claim.getPatientPortion()))), true));
        b.add(Text.closing("Generated from the practice's records at the time of printing. Contact the practice for any discrepancy with the scheme's own records."));
        return page(brand, company, "CLAIM SUBMISSION RECORD", b);
    }

    static RecordDocument statement(DocumentBranding brand, String company, ClinicStatementOfAccountService.PatientStatement s, List<StatementRefundRules.Line> handedBack, LocalDate today) {
        List<Block> b = new ArrayList<>();
        String period = (s.periodFrom() != null ? s.periodFrom().format(SHORT) : "All time") + " – " + (s.periodTo() != null ? s.periodTo().format(SHORT) : "present");
        b.add(new Facts(List.of(Fact.of("Patient: " + s.patientName()), Fact.of("Generated: " + today.format(DATE)),
                Fact.of("Period: " + period), Fact.of(s.patientPhone() != null ? s.patientPhone() : ""))));
        b.add(new Amount("BALANCE OWING", zar(s.balance())));

        b.add(new Section(2, "CLAIMS / VISITS"));
        List<List<Cell>> claims = new ArrayList<>();
        for (var c : s.claims()) claims.add(List.of(Cell.of(day(c.date())), Cell.of(dash(c.schemeName())), Cell.of(zar(c.grossAmount())), Cell.of(zar(c.schemePortion())),
                Cell.strong(zar(c.patientPortion())), Cell.of(c.status())));
        b.add(new Table(List.of(new Column("Date", 1, false), new Column("Scheme", 2.2, false), new Column("Gross", 1.1, true), new Column("Scheme paid", 1.2, true),
                new Column("Patient portion", 1.35, true), new Column("Status", 1.6, false)), claims, null, "No claims in this period."));

        b.add(new Section(2, "PAYMENTS RECEIVED"));
        List<List<Cell>> payments = new ArrayList<>();
        for (var p : s.payments()) payments.add(List.of(Cell.of(day(p.date())), Cell.of(dash(p.method())), Cell.strong(zar(p.amount())), Cell.of(dash(p.reference()))));
        b.add(new Table(List.of(new Column("Date", 1.5, false), new Column("Method", 1.5, false), new Column("Amount", 1, true), new Column("Reference", 2, false)),
                payments, null, "No payments recorded in this period."));

        List<Row> totals = new ArrayList<>();
        totals.add(new Row("Total patient portion", zar(s.totalPatientPortion())));
        if (s.credited() != null && s.credited().signum() > 0) totals.add(new Row("Less credit notes", "- " + zar(s.credited())));
        totals.add(new Row("Total paid", zar(s.totalPaid())));
        if (s.handedBack() != null && s.handedBack().signum() > 0) totals.add(new Row("Less money handed back", "- " + zar(s.handedBack())));
        totals.add(new Row("Balance owing", zar(s.balance())));
        b.add(new Totals(totals, true));

        // No reason is printed for money handed back.
        if (!handedBack.isEmpty()) {
            b.add(new Section(2, "HANDED BACK TO YOU"));
            List<List<Cell>> back = new ArrayList<>();
            for (var l : handedBack) back.add(List.of(Cell.of(day(l.date())), Cell.strong(zar(l.amount()))));
            b.add(new Table(List.of(new Column("Date", 1.5, false), new Column("Amount", 1, true)), back, null, null));
            b.add(Text.note(StatementRefundRules.note(StatementRefundRules.total(handedBack), s.handedBack())));
        }
        b.add(Text.closing("Please remit payment for any outstanding balance at your earliest convenience. Contact the practice with any queries."));
        return page(brand, company, "STATEMENT OF ACCOUNT", b);
    }

    /** It says nothing about tax or the law, and the reason given when it was issued is internal and is not printed. */
    static RecordDocument creditNote(DocumentBranding brand, String company, ClinicCreditNoteService.CreditNote note, ClinicPatient patient, ClinicClaim claim) {
        return page(brand, company, "CREDIT NOTE", List.of(
                new Facts(List.of(Fact.of("Patient: " + patient.getFullName()), Fact.strong("Credit note no: " + note.label()),
                        Fact.of("Visit of: " + (claim.getCreatedAt() == null ? "" : claim.getCreatedAt().atZone(SAST).toLocalDate().format(DATE))),
                        Fact.of("Date: " + note.issuedAt().atZone(SAST).toLocalDate().format(DATE)))),
                new Amount("Amount credited to your account for this visit", zar(note.amount())),
                Text.note("This amount reduces what you owe the practice for the visit above.")));
    }

    static RecordDocument labSummary(DocumentBranding brand, String company, ClinicLabResult r, ClinicPatient patient, List<Map<String, Object>> markers) {
        List<Block> b = new ArrayList<>();
        b.add(new Facts(List.of(
                Fact.of("Patient: " + (patient != null ? patient.getFullName() : r.getPatientNameRaw() != null ? r.getPatientNameRaw() + " (unmatched)" : "—")),
                Fact.of("Collected: " + (r.getCollectedAt() != null ? r.getCollectedAt().atZone(SAST).toLocalDate().format(DATE) : "—")),
                Fact.of("Reference: " + dash(r.getLabReference())), Fact.of("Source: " + dash(r.getSource())))));
        b.add(new Section(2, "RESULTS"));
        if (markers.isEmpty()) {
            b.add(new Notice("No structured marker data is available for this result — see the uploaded document and interpretation below.", Tone.MUTED));
        } else {
            List<List<Cell>> rows = new ArrayList<>();
            for (Map<String, Object> m : markers) {
                String flag = str(m.get("flag"));
                boolean abnormal = m.get("flag") != null && !flag.isBlank() && !"N".equalsIgnoreCase(flag) && !"NORMAL".equalsIgnoreCase(flag);
                rows.add(List.of(Cell.of(str(m.get("marker"))), new Cell(str(m.get("value")), abnormal ? Tone.BAD : Tone.STRONG), Cell.of(str(m.get("unit"))),
                        Cell.of(str(m.get("refRange"))), new Cell(flag, abnormal ? Tone.BAD : Tone.MUTED)));
            }
            b.add(new Table(List.of(new Column("Marker", 2, false), new Column("Value", 1, false), new Column("Unit", 1, false), new Column("Reference range", 1.5, false),
                    new Column("Flag", 0.8, false)), rows, null, null));
        }
        if (r.getInterpretation() != null && !r.getInterpretation().isBlank()) {
            b.add(new Section(2, "INTERPRETATION"));
            b.add(Text.of(r.getInterpretation()));
        }
        b.add(Text.closing("This summary is provided for the patient's own records. Always discuss results with your treating practitioner before acting on them."));
        return page(brand, company, "LAB RESULT SUMMARY", b);
    }

    private static String zar(BigDecimal v) { return "R " + String.format(Locale.US, "%,.2f", v != null ? v : BigDecimal.ZERO); }
    private static String day(LocalDate d) { return d != null ? d.format(SHORT) : "—"; }
    private static String dash(String s) { return s != null ? s : "—"; }
    private static String str(Object o) { return o != null ? o.toString() : "—"; }

    /** The practitioner's name with one "Dr." in front, whether or not the stored name already has it. */
    private static String drName(String fullName) { return za.co.handyflow.platform.clinic.application.internal.document.ClinicalDocumentRules.drName(fullName); }
}
