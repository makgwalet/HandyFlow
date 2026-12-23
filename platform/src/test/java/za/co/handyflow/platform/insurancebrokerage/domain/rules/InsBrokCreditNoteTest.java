package za.co.handyflow.platform.insurancebrokerage.domain.rules;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.insurancebrokerage.domain.model.InsBrokCommissionInvoice;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class InsBrokCreditNoteTest {

    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static final String BASE = "src/main/java/za/co/handyflow/platform/insurancebrokerage/";
    private static String src(String rel) throws IOException { return Files.readString(Path.of(BASE + rel)); }

    private static InsBrokCommissionInvoice invoice(String subtotal, String vat) {
        InsBrokCommissionInvoice i = InsBrokCommissionInvoice.create(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "IB-CI-00001", "d",
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 31), d(subtotal), d(vat));
        i.markSent();
        return i;
    }

    @Test void draft_invoice_cannot_be_credited() {
        assertThat(InsBrokCreditNoteRules.problem("DRAFT", d("100"), d("10"), "Policy cancelled")).isNotNull();
    }
    @Test void amount_must_be_positive_cents_and_within_balance() {
        assertThat(InsBrokCreditNoteRules.problem("SENT", d("100"), d("0"), "Policy cancelled")).isNotNull();
        assertThat(InsBrokCreditNoteRules.problem("SENT", d("100"), d("-5"), "Policy cancelled")).isNotNull();
        assertThat(InsBrokCreditNoteRules.problem("SENT", d("100"), d("10.005"), "Policy cancelled")).isNotNull();
        assertThat(InsBrokCreditNoteRules.problem("SENT", d("100"), d("100.01"), "Policy cancelled")).isNotNull();
        assertThat(InsBrokCreditNoteRules.problem("SENT", d("100"), d("100.00"), "Policy cancelled")).isNull();
        assertThat(InsBrokCreditNoteRules.problem("PAID", d("0"), d("1"), "Policy cancelled")).isNotNull();
        assertThat(InsBrokCreditNoteRules.problem("SENT", null, d("1"), "Policy cancelled")).isNotNull();
    }
    @Test void reason_is_needed_short_long_and_without_id_numbers() {
        assertThat(InsBrokCreditNoteRules.reasonProblem(null)).isNotNull();
        assertThat(InsBrokCreditNoteRules.reasonProblem("abcd")).isNotNull();
        assertThat(InsBrokCreditNoteRules.reasonProblem("    ab   ")).isNotNull();
        assertThat(InsBrokCreditNoteRules.reasonProblem("abcde")).isNull();
        assertThat(InsBrokCreditNoteRules.reasonProblem("x".repeat(300))).isNull();
        assertThat(InsBrokCreditNoteRules.reasonProblem("x".repeat(301))).isNotNull();
        assertThat(InsBrokCreditNoteRules.reasonProblem("For client 8001015009087 refund")).isNotNull();
    }
    @Test void vat_part_follows_the_invoice_share() {
        // invoice total 115, vat 15: a credit of 23 carries 3
        assertThat(InsBrokCreditNoteRules.vatPart(d("23.00"), d("115.00"), d("15.00"), d("0"), d("0")).compareTo(d("3.00")) == 0).isTrue();
    }
    @Test void credits_together_never_leave_a_cent_over_or_short() {
        BigDecimal total = d("100.00"), vat = d("13.04"); // awkward share
        BigDecimal credited = BigDecimal.ZERO, vatCredited = BigDecimal.ZERO;
        BigDecimal[] parts = {d("33.33"), d("33.33"), d("33.34")};
        for (BigDecimal p : parts) {
            BigDecimal v = InsBrokCreditNoteRules.vatPart(p, total, vat, credited, vatCredited);
            credited = credited.add(p); vatCredited = vatCredited.add(v);
        }
        assertThat(credited.compareTo(total) == 0).isTrue();
        assertThat(vatCredited.compareTo(vat) == 0).isTrue();
    }
    @Test void the_last_credit_takes_the_vat_left_even_when_earlier_ones_rounded_down() {
        BigDecimal total = d("100.00"), vat = d("0.04");
        BigDecimal v1 = InsBrokCreditNoteRules.vatPart(d("10.00"), total, vat, d("0"), d("0"));
        BigDecimal v2 = InsBrokCreditNoteRules.vatPart(d("10.00"), total, vat, d("10.00"), v1);
        BigDecimal v3 = InsBrokCreditNoteRules.vatPart(d("80.00"), total, vat, d("20.00"), v1.add(v2));
        assertThat(v1.add(v2).add(v3).compareTo(vat) == 0).isTrue();
    }
    @Test void vat_rounds_half_up_to_the_cent() {
        assertThat(InsBrokCreditNoteRules.vatPart(d("0.50"), d("100.00"), d("15.00"), d("0"), d("0")).compareTo(d("0.08")) == 0).isTrue();
    }
    @Test void a_fully_settled_invoice_says_so() {
        assertThat(InsBrokCreditNoteRules.problem("PAID", d("0"), d("1"), "Policy cancelled")).contains("nothing left owing");
        assertThat(InsBrokCreditNoteRules.problem("SENT", d("10"), d("11"), "Policy cancelled")).contains("more than the balance");
    }
    @Test void no_vat_invoice_gives_no_vat() {
        assertThat(InsBrokCreditNoteRules.vatPart(d("50"), d("100"), d("0"), d("0"), d("0")).signum()).isEqualTo(0);
    }
    @Test void vat_part_never_exceeds_vat_left() {
        assertThat(InsBrokCreditNoteRules.vatPart(d("99.99"), d("100"), d("14"), d("0"), d("13.99")).compareTo(d("0.01")) <= 0).isTrue();
    }
    @Test void number_has_fixed_format() {
        assertThat(InsBrokCreditNoteRules.number(7)).isEqualTo("IB-CN-00007");
    }

    @Test void credit_lowers_balance_and_closes_unpaid_invoice_as_credited() {
        InsBrokCommissionInvoice i = invoice("100.00", "15.00");
        i.applyCredit(d("40.00"));
        assertThat(i.balance().compareTo(d("75.00")) == 0).isTrue();
        assertThat(i.getStatus()).isEqualTo("SENT");
        i.applyCredit(d("75.00"));
        assertThat(i.balance().signum()).isEqualTo(0);
        assertThat(i.getStatus()).isEqualTo("CREDITED");
    }
    @Test void credit_after_part_payment_closes_as_paid() {
        InsBrokCommissionInvoice i = invoice("100.00", "15.00");
        i.recordPayment(d("50.00"));
        i.applyCredit(d("65.00"));
        assertThat(i.getStatus()).isEqualTo("PAID");
        assertThat(i.getPaidAt() != null).isTrue();
    }
    @Test void payment_after_credit_closes_as_paid() {
        InsBrokCommissionInvoice i = invoice("100.00", "15.00");
        i.applyCredit(d("15.00"));
        i.recordPayment(d("100.00"));
        assertThat(i.getStatus()).isEqualTo("PAID");
    }
    @Test void partial_payment_after_credit_stays_partial() {
        InsBrokCommissionInvoice i = invoice("100.00", "15.00");
        i.applyCredit(d("15.00"));
        i.recordPayment(d("10.00"));
        assertThat(i.getStatus()).isEqualTo("PARTIAL");
    }
    @Test void credit_over_balance_is_refused_by_the_entity() {
        InsBrokCommissionInvoice i = invoice("100.00", "0.00");
        i.recordPayment(d("60.00"));
        try { i.applyCredit(d("40.01")); assertThat(false).isTrue(); } catch (IllegalArgumentException expected) { }
        assertThat(i.getCreditedAmount().signum()).isEqualTo(0);
    }

    @Test void service_is_wired_to_rules_ledger_history_and_company_scope() throws IOException {
        String s = src("application/internal/InsBrokCommissionInvoiceService.java");
        int at = s.indexOf("public InsBrokCommissionInvoice issueCreditNote");
        assertThat(at).isGreaterThan(-1);
        String m = s.substring(at, s.indexOf("public List<java.util.Map<String, Object>> creditNotes", at));
        assertThat(m).contains("findActive(tenantId, id)");
        assertThat(m).contains("InsBrokCreditNoteRules.problem(");
        assertThat(m).contains("InsBrokCreditNoteRules.vatPart(");
        assertThat(m).contains("WHERE tenant_id = ? AND invoice_id = ?");
        assertThat(m).contains("applyCredit(amount)");
        assertThat(m).contains("history.record(");
        assertThat(m).contains("postCreditNoteJournal(");
        assertThat(m).doesNotContain("LocalDate.now()");
        String j = s.substring(s.indexOf("private void postCreditNoteJournal"));
        assertThat(j).contains("PostingKeys.of(\"insurancebrokerage\", \"commission-credit-note\", noteId)");
        assertThat(j).contains("postOnceOrRecord(");
        assertThat(j).contains("recordUnexpectedPostingFailure(");
        assertThat(j).doesNotContain("0.15").doesNotContain("15%");
    }
    @Test void endpoints_need_the_module_and_the_right_rights() throws IOException {
        String c = src("api/InsBrokCommissionInvoiceController.java");
        int post = c.indexOf("@PostMapping(\"/commission-invoices/{id}/credit-notes\")");
        assertThat(post).isGreaterThan(-1);
        String block = c.substring(post, c.indexOf("@GetMapping(\"/commission-invoices/{id}/credit-notes\")"));
        assertThat(block).contains("INSURANCEBROKERAGE_MANAGE").doesNotContain("INSURANCEBROKERAGE_READ");
        assertThat(block).contains("featureGuard.requireModule(\"insurancebrokerage\")").contains("no-store");
    }
    @Test void migration_locks_credit_notes_and_holds_no_identity_data() throws IOException {
        String sql = Files.readString(Path.of("src/main/resources/db/migration/V1471__insbrok_credit_notes.sql"));
        assertThat(sql).contains("BEFORE UPDATE OR DELETE").contains("23514").contains("length(btrim(reason)) >= 5");
        assertThat(sql.toLowerCase()).doesNotContain("id_number");
    }
}
