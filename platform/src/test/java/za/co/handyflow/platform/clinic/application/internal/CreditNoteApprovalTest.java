package za.co.handyflow.platform.clinic.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Second-person approval of patient credit notes (patch 1022, owner decision 26 Dec 2026: always; Practice Manager and Clinic Administrator approve).
 * The rules are tested directly; the service, controller, templates and migration are checked by their source text because Spring cannot run here.
 */
class CreditNoteApprovalTest {

    private static final String BASE = "src/main/java/za/co/handyflow/platform/clinic/";
    private static String read(String p) throws Exception {
        return Files.readString(Path.of(BASE + p)).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)^\\s*//.*$", "");
    }
    private static String sql() throws Exception {
        return Files.readString(Path.of("src/main/resources/db/migration/V1511__clinic_credit_note_approval.sql")).replaceAll("(?m)--.*$", "");
    }
    private static int count(String s, String sub) { int n = 0, i = 0; while ((i = s.indexOf(sub, i)) >= 0) { n++; i += sub.length(); } return n; }
    private static BigDecimal m(String v) { return new BigDecimal(v); }

    @Test void theRequesterCannotDecideTheirOwnRequest() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        assertThat(CreditNoteRules.secondPersonProblem(a, a)).isEqualTo("A second person must decide this; you asked for it.");
        assertThat(CreditNoteRules.secondPersonProblem(a, b)).isNull();
        assertThat(CreditNoteRules.secondPersonProblem(a, null)).isEqualTo("Your user could not be identified, so this cannot be recorded.");
    }

    @Test void turningARequestDownNeedsARealReason() {
        assertThat(CreditNoteRules.decisionNote("  Amount does not match the visit  ")).isEqualTo("Amount does not match the visit");
        String tooShort = null, tooLong = null;
        try { CreditNoteRules.decisionNote("no"); } catch (IllegalArgumentException e) { tooShort = e.getMessage(); }
        try { CreditNoteRules.decisionNote("x".repeat(501)); } catch (IllegalArgumentException e) { tooLong = e.getMessage(); }
        try { CreditNoteRules.decisionNote(null); } catch (IllegalArgumentException e) { assertThat(e.getMessage()).isEqualTo("Say why it is turned down, in at least 10 characters"); }
        assertThat(tooShort).isEqualTo("Say why it is turned down, in at least 10 characters");
        assertThat(tooLong).isEqualTo("Keep the note under 500 characters");
    }

    @Test void whatIsAlreadyWaitingCountsAgainstWhatCanBeAskedFor() {
        assertThat(CreditNoteRules.askable(m("300"), m("50"), m("100")).toPlainString()).isEqualTo("150");
        assertThat(CreditNoteRules.askable(m("300"), null, null).toPlainString()).isEqualTo("300");
        assertThat(CreditNoteRules.askable(m("300"), m("200"), m("200")).signum()).isEqualTo(0);
    }

    @Test void askingChangesNothingAndOnlyApprovalIssuesTheCreditNote() throws Exception {
        String s = read("application/internal/ClinicCreditNoteService.java");
        int req = s.indexOf("public Request request(");
        int app = s.indexOf("public CreditNote approve(");
        int rej = s.indexOf("public Request reject(");
        int now = s.indexOf("private CreditNote issueNow(");
        assertThat(req > 0 && req < app && app < rej && rej < now).isTrue();
        String ask = s.substring(req, app);
        assertThat(ask.contains("INSERT INTO clinic_credit_notes")).isFalse();
        assertThat(ask.contains("INSERT INTO clinic_credit_note_requests (id, tenant_id, patient_id, claim_id, amount, reason, requested_by) VALUES (?,?,?,?,?,?,?)")).isTrue();
        assertThat(ask.contains("CreditNoteRules.askable((BigDecimal) c.get(0)[1], already, waiting)")).isTrue();
        assertThat(ask.contains("AND status = 'PENDING'")).isTrue();
        assertThat(ask.contains("\"REJECTED\".equals(status) || \"VOIDED\".equals(status) || \"DRAFT\".equals(status)")).isTrue();
        // only the approval can issue
        assertThat(count(s, "issueNow(")).isEqualTo(2);
        String approve = s.substring(app, rej);
        assertThat(approve.contains("issueNow(tenant, r.claimId(), r.amount(), r.reason(), r.requestedBy(), approver)")).isTrue();
        int problem = approve.indexOf("CreditNoteRules.secondPersonProblem(r.requestedBy(), approver)");
        int issue = approve.indexOf("issueNow(");
        assertThat(problem > 0 && problem < issue).isTrue();
        assertThat(approve.contains("throw new org.springframework.security.access.AccessDeniedException(problem)")).isTrue();
        assertThat(approve.contains("status = 'APPROVED', decided_by = ?, decided_at = now(), credit_note_id = ? WHERE id = ? AND tenant_id = ? AND status = 'PENDING'")).isTrue();
        // the amount is checked again at approval against what is left now
        String issueNow = s.substring(now);
        assertThat(issueNow.contains("CreditNoteRules.checkAmount(amount, CreditNoteRules.creditable((BigDecimal) c.get(0)[1], already))")).isTrue();
        assertThat(issueNow.contains("issued_by, approved_by) VALUES (?,?,?,?,?,?,?,?,?)")).isTrue();
        assertThat(issueNow.contains("id, t, number, patientId, claimId, a, reason, by, approvedBy")).isTrue();
    }

    @Test void turningDownAndTakingBackNeverTouchTheAccount() throws Exception {
        String s = read("application/internal/ClinicCreditNoteService.java");
        int rej = s.indexOf("public Request reject(");
        int wd = s.indexOf("public Request withdraw(");
        int list = s.indexOf("public List<Request> requests(");
        assertThat(rej > 0 && rej < wd && wd < list).isTrue();
        String reject = s.substring(rej, wd), withdraw = s.substring(wd, list);
        assertThat(reject.contains("CreditNoteRules.secondPersonProblem(r.requestedBy(), decider)")).isTrue();
        assertThat(reject.contains("CreditNoteRules.decisionNote(rawNote)")).isTrue();
        assertThat(reject.contains("status = 'REJECTED', decided_by = ?, decided_at = now(), decision_note = ? WHERE id = ? AND tenant_id = ? AND status = 'PENDING'")).isTrue();
        assertThat(reject.contains("clinic_credit_notes") || withdraw.contains("clinic_credit_notes")).isFalse();
        assertThat(withdraw.contains("if (by == null || !by.equals(r.requestedBy())) throw new org.springframework.security.access.AccessDeniedException(")).isTrue();
        assertThat(withdraw.contains("status = 'WITHDRAWN', decided_by = ?, decided_at = now() WHERE id = ? AND tenant_id = ? AND status = 'PENDING'")).isTrue();
        assertThat(s.contains("FOR UPDATE OF r")).isTrue();
        assertThat(s.contains("if (!\"PENDING\".equals(r.get(0).status())) throw new IllegalStateException(\"This request has already been decided.\");")).isTrue();
        // every query of the requests stays inside the practice
        for (String line : s.split("\\n")) if ((line.contains("FROM clinic_credit_note_requests") && !line.contains("REQUEST_SELECT") && !line.contains("JOIN")) || line.contains("UPDATE clinic_credit_note_requests")) assertThat(line.contains("tenant_id = ?")).isTrue();
        assertThat(count(s, "WHERE r.tenant_id = ?")).isEqualTo(3);
        // each decision is audited by the person who made it, without the reason text
        assertThat(s.contains("audit(t, by, \"CLINIC_CREDIT_NOTE_REQUESTED\"")).isTrue();
        assertThat(s.contains("audit(t, approver, \"CLINIC_CREDIT_NOTE_APPROVED\"")).isTrue();
        assertThat(s.contains("audit(t, decider, \"CLINIC_CREDIT_NOTE_REJECTED\", \"CLINIC_CREDIT_NOTE_REQUEST\", requestId, \"{}\")")).isTrue();
        assertThat(s.contains("audit(t, by, \"CLINIC_CREDIT_NOTE_WITHDRAWN\"")).isTrue();
        assertThat(s.contains("audit(t, approvedBy, \"CLINIC_PATIENT_CREDIT_NOTE\"")).isTrue();
        for (String line : s.split("\\n")) if (line.contains("log.warn(") ) assertThat(line.contains("reason") || line.contains("note=\" + ") || line.contains("rawNote")).isFalse();
    }

    @Test void theEndpointsHaveTheirOwnRights() throws Exception {
        String c = read("api/ClinicBillingController.java");
        int ask = c.indexOf("@PostMapping(\"/credit-notes\")");
        assertThat(ask > 0 && c.substring(ask, ask + 120).contains("hasAuthority('CLINIC_CREDIT_NOTE_ISSUE')")).isTrue();
        assertThat(c.contains("creditNotes.request(TenantContext.getTenantIdAsObject(), body.claimId(), body.amount(), body.reason(), TenantContext.getCurrentUserId())")).isTrue();
        assertThat(c.contains("creditNotes.issue(")).isFalse();
        int list = c.indexOf("@GetMapping(\"/credit-note-requests\")");
        assertThat(list > 0 && c.substring(list, list + 140).contains("hasAnyAuthority('CLINIC_CREDIT_NOTE_APPROVE', 'CLINIC_CREDIT_NOTE_ISSUE')")).isTrue();
        for (String path : new String[]{"approve", "reject"}) {
            int i = c.indexOf("@PostMapping(\"/credit-note-requests/{id}/" + path + "\")");
            assertThat(i > 0 && c.substring(i, i + 140).contains("hasAuthority('CLINIC_CREDIT_NOTE_APPROVE')")).isTrue();
        }
        int w = c.indexOf("@PostMapping(\"/credit-note-requests/{id}/withdraw\")");
        assertThat(w > 0 && c.substring(w, w + 140).contains("hasAuthority('CLINIC_CREDIT_NOTE_ISSUE')")).isTrue();
        assertThat(c.contains("creditNotes.approve(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId())")).isTrue();
        assertThat(c.contains("creditNotes.reject(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId(), body == null ? null : body.note())")).isTrue();
        assertThat(c.contains("creditNotes.withdraw(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId())")).isTrue();
        assertThat(c.contains("Credit note asked for. It takes effect when a second person approves it.")).isTrue();
    }

    @Test void thePracticeManagerAndClinicAdministratorApproveAndNoOtherRoleDoes() throws Exception {
        String t = read("application/internal/ClinicRoleTemplates.java");
        for (String role : new String[] {"PRACTICE_MANAGER", "CLINIC_ADMINISTRATOR", "AUDITOR", "BILLING_OFFICER", "DOCTOR", "RECEPTION"}) {
            int i = t.indexOf("t.put(\"" + role + "\"");
            int j = t.indexOf("t.put(", i + 5);
            if (j < 0) j = t.length();
            boolean has = t.substring(i, j).contains("P.CLINIC_CREDIT_NOTE_APPROVE");
            boolean wanted = role.equals("PRACTICE_MANAGER") || role.equals("CLINIC_ADMINISTRATOR");
            assertThat(role + " " + has).isEqualTo(role + " " + wanted);
        }
        assertThat(count(t, "P.CLINIC_CREDIT_NOTE_APPROVE")).isEqualTo(2);
        assertThat(read("application/internal/ClinicPermission.java").contains("CLINIC_CREDIT_NOTE_APPROVE(Group.BILLING, Kind.MANAGE, null, true,")).isTrue();
        // never granted by a coarse permission
        assertThat(read("application/internal/ClinicPermission.java").contains("CLINIC_CREDIT_NOTE_APPROVE(Group.BILLING, Kind.MANAGE, \"")).isFalse();
    }

    @Test void theMigrationMakesDecisionsFinalAndRequiresADifferentPerson() throws Exception {
        String m = sql();
        assertThat(m.contains("CREATE TABLE IF NOT EXISTS clinic_credit_note_requests")).isTrue();
        assertThat(m.contains("CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'WITHDRAWN'))")).isTrue();
        assertThat(m.contains("CHECK (status NOT IN ('APPROVED', 'REJECTED') OR decided_by <> requested_by)")).isTrue();
        assertThat(m.contains("CHECK (status <> 'WITHDRAWN' OR decided_by = requested_by)")).isTrue();
        assertThat(m.contains("CHECK ((status = 'APPROVED') = (credit_note_id IS NOT NULL))")).isTrue();
        assertThat(m.contains("CHECK (status <> 'REJECTED' OR length(btrim(COALESCE(decision_note, ''))) >= 10)")).isTrue();
        assertThat(m.contains("CHECK (amount > 0)") && m.contains("length(btrim(reason)) >= 10")).isTrue();
        assertThat(m.contains("A credit note request cannot be deleted.") && m.contains("A decided credit note request cannot be changed.") && m.contains("A credit note request cannot be changed.")).isTrue();
        assertThat(m.contains("IF OLD.status <> 'PENDING' THEN")).isTrue();
        assertThat(m.contains("RAISE EXCEPTION 'A credit note request cannot be deleted.'")).isTrue();
        assertThat(m.contains("OR NEW.amount IS DISTINCT FROM OLD.amount") && m.contains("OR NEW.reason IS DISTINCT FROM OLD.reason") && m.contains("OR NEW.requested_by IS DISTINCT FROM OLD.requested_by")).isTrue();
        assertThat(m.contains("BEFORE UPDATE OR DELETE ON clinic_credit_note_requests")).isTrue();
        assertThat(m.contains("ALTER TABLE clinic_credit_notes ADD COLUMN IF NOT EXISTS approved_by UUID")).isTrue();
        assertThat(m.contains("DELETE FROM") || m.contains("UPDATE clinic_credit_notes") || m.contains("DROP TABLE")).isFalse();
        assertThat(m.contains("'CLINIC_CREDIT_NOTE_APPROVE'") && m.contains("'FINANCIAL', true, 'ADMIN')")).isTrue();
        assertThat(m.contains("WHERE old.name = 'CLINIC_REPORT_READ'") && m.contains("WHERE NOT EXISTS") && m.contains("ON CONFLICT (name) DO NOTHING")).isTrue();
        assertThat(m.contains("token_version = t.token_version + 1")).isTrue();
    }
}
