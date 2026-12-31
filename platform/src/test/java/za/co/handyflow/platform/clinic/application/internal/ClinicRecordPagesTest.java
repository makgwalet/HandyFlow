package za.co.handyflow.platform.clinic.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.shared.document.*;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static za.co.handyflow.platform.clinic.application.internal.ClinicSamples.*;

/** The clinic's account and laboratory papers on the real print engine: the same words as the iText papers, and the approved look. */
class ClinicRecordPagesTest {

    private static final HtmlPdfDocumentRenderer PRINTER = new HtmlPdfDocumentRenderer();

    private static DocumentBranding brand(String logo) { return DocumentBranding.of(COMPANY, "TEAL", logo, null, false); }
    private static byte[] print(RecordDocument d) { return PRINTER.pdf(RecordDocument.TEMPLATE, d.model()); }

    private static RecordDocument invoice(String logo, int n) { return ClinicRecordPages.invoice(brand(logo), COMPANY, claim(n), patient(), practitioner(), TODAY); }
    private static RecordDocument claimRecord(String logo, int n) { return ClinicRecordPages.claimRecord(brand(logo), COMPANY, claim(n), patient(), practitioner()); }
    private static RecordDocument statement(String logo, int n) {
        var s = ClinicSamples.statement(n);
        return ClinicRecordPages.statement(brand(logo), COMPANY, s, StatementRefundRules.inPeriod(refunds(), s.periodFrom(), s.periodTo()), TODAY);
    }
    private static RecordDocument creditNote(String logo) { return ClinicRecordPages.creditNote(brand(logo), COMPANY, ClinicSamples.creditNote(), patient(), claim(1)); }
    private static RecordDocument lab(String logo, int n) { return ClinicRecordPages.labSummary(brand(logo), COMPANY, labResult(), patient(), markers(n)); }

    private static void check(String key, RecordDocument d) {
        byte[] pdf = print(d);
        PrintedLook.sameWordsAsBefore(key, pdf);
        PrintedLook.looksAsApproved(key, pdf);
    }

    @Test void thePatientInvoice() { check("clinic-patient-invoice", invoice(PrintedLook.logo(), 4)); }
    @Test void theClaimRecord() { check("clinic-claim-record", claimRecord(PrintedLook.logo(), 4)); }
    @Test void theStatement() { check("clinic-statement", statement(PrintedLook.logo(), 4)); }
    @Test void theCreditNote() { check("clinic-credit-note", creditNote(PrintedLook.logo())); }
    @Test void theLabSummary() { check("clinic-lab-summary", lab(PrintedLook.logo(), 4)); }

    @Test void aMissingOrBrokenLogoChangesNoWord() {
        for (String logo : new String[]{null, "data:image/png;base64,AAAAAAAAAAAAAAAA", "https://example.test/logo.png"}) {
            PrintedLook.sameWordsAsBefore("clinic-patient-invoice", print(invoice(logo, 4)));
            PrintedLook.sameWordsAsBefore("clinic-statement", print(statement(logo, 4)));
        }
    }

    @Test void aLongStatementKeepsEveryRowAndRepeatsItsHeading() {
        byte[] pdf = print(statement(null, 650));
        assertTrue(PrintedLook.pages(pdf) >= 30, PrintedLook.pages(pdf) + " pages");
        String text = PrintedLook.text(pdf);
        assertEquals(520, count(text, "Sample Medical Scheme"));
        assertEquals(325, count(text, "CARD") + count(text, "EFT"));
        assertTrue(count(text, "Patient portion") > 15);
        assertTrue(text.contains("Page 1 of " + PrintedLook.pages(pdf)));
    }

    @Test void aLongInvoiceAndClaimKeepEveryLine() {
        assertEquals(3 * 500 + 3, count(PrintedLook.text(print(invoice(null, 500))), "R "), "three amounts a line, two totals and the amount due");
        assertEquals(125, count(PrintedLook.text(print(claimRecord(null, 500))), "CONSULTATION"));
    }

    @Test void namesKeepTheirLetters() {
        String text = PrintedLook.text(print(ClinicRecordPages.invoice(brand(null), COMPANY, claim(1), patient("Ṱhilivhali", "Ṋemaḓzivhanani-Ḽukhwareni"), practitioner(), TODAY)));
        assertTrue(text.contains("Ṱhilivhali Ṋemaḓzivhanani-Ḽukhwareni"), text);
    }

    @Test void aResultWithoutAFlagIsNotShownAsAbnormal() {
        var table = lab(null, 4).blocks().stream().filter(RecordDocument.Table.class::isInstance).map(RecordDocument.Table.class::cast).findFirst().orElseThrow();
        assertEquals(List.of("STRONG", "BAD", "BAD", "STRONG"), table.rows().stream().map(r -> r.get(1).tone().name()).toList());
    }

    @Test void theInternalReasonIsNeverPrinted() {
        assertFalse(PrintedLook.text(print(creditNote(null))).contains("internal"));
        assertFalse(PrintedLook.text(print(statement(null, 4))).contains("internal"));
    }

    @Test void thePracticesOwnColourIsUsedAndTealWithoutOne() {
        TenantDetails none = null;
        assertEquals(DocumentBranding.of("x", "TEAL", null, null, false).accent(), ClinicRecordPages.brand(none, null).accent());
        assertEquals(DocumentBranding.of("x", "NAVY", null, null, false).accent(), ClinicRecordPages.brand(none, "NAVY").accent());
    }

    private static int count(String s, String what) { return s.split(java.util.regex.Pattern.quote(what), -1).length - 1; }
}
