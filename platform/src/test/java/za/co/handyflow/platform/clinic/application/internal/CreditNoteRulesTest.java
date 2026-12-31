package za.co.handyflow.platform.clinic.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Patient credit notes (patch 1008, CLINIC-DEC-005): the arithmetic, the wording, and where credit notes are taken off. */
class CreditNoteRulesTest {

    private static BigDecimal m(String s) { return new BigDecimal(s); }
    private static String refused(java.util.function.Supplier<?> f) { try { f.get(); return null; } catch (IllegalArgumentException e) { return e.getMessage(); } }

    @Test void whatCanStillBeCreditedIsThePortionLessEarlierCreditsAndNeverNegative() {
        assertThat(CreditNoteRules.creditable(m("100.00"), m("30.00")).toPlainString()).isEqualTo("70.00");
        assertThat(CreditNoteRules.creditable(m("100.00"), null).toPlainString()).isEqualTo("100.00");
        assertThat(CreditNoteRules.creditable(null, null).signum()).isEqualTo(0);
        assertThat(CreditNoteRules.creditable(m("100.00"), m("120.00")).signum()).isEqualTo(0);
    }

    @Test void theAmountMustBePositiveInCentsAndWithinWhatIsLeft() {
        assertThat(CreditNoteRules.checkAmount(m("70"), m("70.00")).toPlainString()).isEqualTo("70.00");
        assertThat(CreditNoteRules.checkAmount(m("0.01"), m("70.00")).toPlainString()).isEqualTo("0.01");
        assertThat(CreditNoteRules.checkAmount(m("10.50"), m("70.00")).toPlainString()).isEqualTo("10.50");
        assertThat(refused(() -> CreditNoteRules.checkAmount(null, m("70.00")))).isEqualTo("Enter the amount to credit.");
        assertThat(refused(() -> CreditNoteRules.checkAmount(m("0"), m("70.00")))).isEqualTo("The amount must be more than zero.");
        assertThat(refused(() -> CreditNoteRules.checkAmount(m("-5"), m("70.00")))).isEqualTo("The amount must be more than zero.");
        assertThat(refused(() -> CreditNoteRules.checkAmount(m("10.001"), m("70.00")))).isEqualTo("Use rand and cents only.");
        assertThat(refused(() -> CreditNoteRules.checkAmount(m("70.01"), m("70.00")))).isEqualTo("That is more than is left to credit on this visit (R 70.00).");
        assertThat(refused(() -> CreditNoteRules.checkAmount(m("1"), m("0")))).isEqualTo("This visit has nothing left to credit.");
        assertThat(CreditNoteRules.checkAmount(m("10.100"), m("70.00")).toPlainString()).isEqualTo("10.10");
    }

    @Test void theReasonIsRequiredAndKeptShort() {
        assertThat(CreditNoteRules.reason("  Billed twice by mistake ")).isEqualTo("Billed twice by mistake");
        assertThat(refused(() -> CreditNoteRules.reason(null))).isEqualTo("Give a reason of at least 10 characters");
        assertThat(refused(() -> CreditNoteRules.reason("too short"))).isEqualTo("Give a reason of at least 10 characters");
        assertThat(CreditNoteRules.reason("x".repeat(500)).length()).isEqualTo(500);
        assertThat(refused(() -> CreditNoteRules.reason("x".repeat(501)))).isEqualTo("Keep the reason under 500 characters");
    }

    @Test void theNumberIsLabelledSoItIsNeverMistakenForASchemeCreditNote() {
        assertThat(CreditNoteRules.label(42)).isEqualTo("PCN-000042");
        assertThat(CreditNoteRules.label(1234567)).isEqualTo("PCN-1234567");
    }

    @Test void theBalanceTakesOffCreditsThenPaymentsAndPutsBackWhatWasHandedBack() {
        assertThat(CreditNoteRules.balance(m("300"), m("100"), m("50"), m("0")).toPlainString()).isEqualTo("150");
        assertThat(CreditNoteRules.balance(m("300"), m("100"), m("250"), m("0")).signum()).isEqualTo(0); // paid more than is now owed: nothing owing
        assertThat(CreditNoteRules.balance(m("300"), m("100"), m("250"), m("100")).toPlainString()).isEqualTo("50"); // 200 - (250 - 100)
        assertThat(CreditNoteRules.balance(m("300"), null, null, null).toPlainString()).isEqualTo("300");
        assertThat(CreditNoteRules.balance(m("300"), m("500"), m("0"), m("0")).signum()).isEqualTo(0);
        assertThat(CreditNoteRules.net(m("300"), m("100")).toPlainString()).isEqualTo("200");
        assertThat(CreditNoteRules.net(m("300"), null).toPlainString()).isEqualTo("300");
        assertThat(CreditNoteRules.net(m("300"), m("400")).signum()).isEqualTo(0);
    }

    // ---- wiring (source text; Spring cannot run here) ----
    private static String read(String p) throws Exception {
        return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/clinic/" + p)).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)^\\s*//.*$", "");
    }

    @Test void theServiceChecksBeforeItWritesAndSerialisesTheNumber() throws Exception {
        String s = read("application/internal/ClinicCreditNoteService.java");
        int lock = s.indexOf("FROM clinic_patients WHERE tenant_id = ? AND id = ? FOR UPDATE");
        int sum = s.indexOf("SELECT COALESCE(SUM(amount), 0) FROM clinic_credit_notes WHERE tenant_id = ? AND claim_id = ?");
        int check = s.indexOf("CreditNoteRules.checkAmount(");
        int num = s.indexOf("SELECT COALESCE(MAX(number), 0) + 1 FROM clinic_credit_notes WHERE tenant_id = ?");
        int ins = s.indexOf("INSERT INTO clinic_credit_notes (id, tenant_id, number, patient_id, claim_id, amount, reason, issued_by, approved_by) VALUES (?,?,?,?,?,?,?,?,?)");
        assertThat(lock > 0 && lock < sum && sum < check && check < num && num < ins).isTrue();
        assertThat(s.contains("pg_advisory_xact_lock")).isTrue();
        assertThat(s.contains("\"REJECTED\".equals(status) || \"VOIDED\".equals(status) || \"DRAFT\".equals(status)")).isTrue();
        assertThat(s.contains("if (by == null) throw new IllegalStateException")).isTrue();
        assertThat(s.contains("CLINIC_PATIENT_CREDIT_NOTE")).isTrue();
        assertThat(s.contains("reason") && !s.contains("\"{\\\"reason")).isTrue(); // the reason is not copied into the audit text
        for (String q : new String[]{"FROM clinic_claims WHERE id = ? AND tenant_id = ?", "FROM clinic_credit_notes WHERE tenant_id = ? AND patient_id = ?",
                "WHERE tenant_id = ? AND patient_id = ? GROUP BY claim_id", "WHERE k.tenant_id = ? AND c.status NOT IN ('REJECTED','VOIDED') GROUP BY k.patient_id"})
            assertThat(s.contains(q)).as(q).isTrue();
    }

    @Test void theEndpointsNeedTheirOwnRights() throws Exception {
        String c = read("api/ClinicBillingController.java");
        int i = c.indexOf("@PostMapping(\"/credit-notes\")");
        assertThat(i > 0 && c.substring(i, i + 120).contains("hasAuthority('CLINIC_CREDIT_NOTE_ISSUE')")).isTrue();
        int j = c.indexOf("@GetMapping(\"/patients/{patientId}/credit-notes\")");
        assertThat(j > 0 && c.substring(j, j + 120).contains("hasAuthority('CLINIC_PAYMENT_READ')")).isTrue();
    }

    @Test void creditsAreTakenOffTheAccountTheOutstandingListTheVisitsOwedAndTheStatement() throws Exception {
        assertThat(read("application/internal/ClinicAccountService.java").contains("CreditNoteRules.net(claim.getPatientPortion(), credited.get(claim.getId()))")).isTrue();
        String b = read("application/internal/ClinicBillingService.java");
        assertThat(b.contains("creditNotes.creditedByPatient(tenantId.getValue())") && b.contains("totalBilled = CreditNoteRules.net(totalBilled, credited.get(patientId));")).isTrue();
        assertThat(read("application/internal/ClinicPatientReceivableService.java").contains("- COALESCE((SELECT SUM(k.amount) FROM clinic_credit_notes k WHERE k.tenant_id = c.tenant_id AND k.claim_id = c.id), 0) AS owed")).isTrue();
        String st = read("application/internal/ClinicStatementOfAccountService.java");
        assertThat(st.contains("creditNotes.creditedForPatient(tenantId.getValue(), patientId)") && st.contains("CreditNoteRules.net(totalPatientPortion, credited)")).isTrue();
        assertThat(read("application/internal/ClinicRecordPages.java").contains("\"Less credit notes\"")).isTrue();
        assertThat(read("application/internal/ClinicRecordPages.java").contains("PCN")).isFalse(); // no reason or number is printed
    }

    @Test void theRightIsGrantedOnlyToTheAdministratorTierAndNoneOfTheOthers() throws Exception {
        String t = read("application/internal/ClinicRoleTemplates.java");
        int clinicAdmin = t.indexOf("t.put(\"CLINIC_ADMINISTRATOR\"");
        assertThat(clinicAdmin > 0 && t.indexOf("P.CLINIC_CREDIT_NOTE_ISSUE", clinicAdmin) > clinicAdmin).isTrue();
        assertThat(t.split("P\\.CLINIC_CREDIT_NOTE_ISSUE", -1).length - 1).isEqualTo(1);
        assertThat(read("application/internal/ClinicPermission.java").contains("CLINIC_CREDIT_NOTE_ISSUE(Group.BILLING, Kind.MANAGE, null, true,")).isTrue();
        String m = Files.readString(Path.of("src/main/resources/db/migration/V1503__clinic_credit_notes.sql")).replaceAll("(?m)--.*$", "");
        assertThat(m.contains("WHERE old.name = 'CLINIC_PAYMENT_REVERSE'") && m.contains("WHERE NOT EXISTS") && m.contains("ON CONFLICT (name) DO NOTHING")).isTrue();
        assertThat(m.contains("BEFORE UPDATE OR DELETE ON clinic_credit_notes") && m.contains("CHECK (amount > 0)") && m.contains("UNIQUE (tenant_id, number)")).isTrue();
        assertThat(m.contains("CREATE TABLE IF NOT EXISTS clinic_credit_notes") && m.contains("DROP TRIGGER IF EXISTS trg_clinic_credit_notes_append_only")).isTrue();
    }

    @Test void theCreditNotePdfIsReadThroughThePatientAndPrintsNeitherTheReasonNorAnyTaxWording() throws Exception {
        String c = read("api/ClinicBillingController.java");
        int i = c.indexOf("@GetMapping(\"/patients/{patientId}/credit-notes/{id}/pdf\")");
        assertThat(i > 0 && c.substring(i, i + 120).contains("hasAuthority('CLINIC_PAYMENT_READ')")).isTrue();
        assertThat(c.contains("creditNotePdf.generate(TenantContext.getTenantIdAsObject(), patientId, id)")).isTrue();
        String p = read("application/internal/ClinicCreditNotePdfService.java");
        assertThat(p.contains("if (!note.patientId().equals(patientId)) throw new ResourceNotFoundException(\"Credit note\"")).isTrue();
        String page = ClinicRecordPages.creditNote(za.co.handyflow.platform.shared.document.DocumentBranding.of("x", null, null, null, false), "x", ClinicSamples.creditNote(), ClinicSamples.patient(), ClinicSamples.claim(1)).blocks().toString();
        assertThat(page.contains(ClinicSamples.creditNote().reason())).isFalse();
        String low = page.toLowerCase();
        for (String w : new String[]{"vat", "tax", "sars", "legal", "popia", "compliant"}) assertThat(java.util.regex.Pattern.compile("\\b" + w + "\\b").matcher(low).find()).as(w).isFalse();
        assertThat(page.contains("PCN-0007") && page.contains("R 1,250.00")).isTrue();
        String svc = read("application/internal/ClinicCreditNoteService.java");
        assertThat(svc.contains("FROM clinic_credit_notes WHERE tenant_id = ? AND id = ?")).isTrue();
    }
}
