package za.co.handyflow.platform.clinic.application.internal;

import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.accounting.application.AccountingFacade;
import za.co.handyflow.platform.accounting.application.PostingKeys;
import za.co.handyflow.platform.accounting.dto.CreateJournalEntryRequest;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

/**
 * Money handed back to a patient against one of their own payments (patch 1000, CLINIC-DEC-005). The refund is recorded first, in a
 * table nobody can edit; the books follow in a second step that never undoes it: a failed posting is queued in Accounting's
 * posting problems. The practice pays the money out itself; nothing here moves money. The payment and its links to visits are
 * not changed.
 */
@Slf4j
@Service
public class ClinicPatientRefundService {

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");

    private final JdbcTemplate jdbc;
    private final AccountingFacade accounting;
    private final ClinicMoneyPostingService postings;

    public ClinicPatientRefundService(JdbcTemplate jdbc, AccountingFacade accounting, ClinicMoneyPostingService postings) {
        this.jdbc = jdbc;
        this.accounting = accounting;
        this.postings = postings;
    }

    /** The bank accounts money can be handed back from: the same list scheme payments are received into (active, linked to a ledger account). */
    public List<za.co.handyflow.platform.clinic.dto.billing.MoneyPostingDtos.BankChoice> banks(TenantId tenant) { return postings.banks(tenant); }

    public record Refund(UUID id, UUID paymentId, UUID patientId, BigDecimal amount, String reason, UUID refundedBy, Instant refundedAt) {}

    /** Records the refund. Locks the payment so two people cannot hand back the same money twice. */
    @Transactional
    public Refund refund(TenantId tenant, UUID paymentId, BigDecimal amount, UUID bankAccountId, String rawReason, UUID by) {
        if (by == null) throw new IllegalStateException("Sign in again: the person who authorises this must be known");
        if (paymentId == null) throw new IllegalArgumentException("Choose the payment.");
        if (bankAccountId == null) throw new IllegalArgumentException("Choose the bank account the money left.");
        String reason = ClaimLedgerRules.reason(rawReason);
        UUID t = tenant.getValue();
        List<Object[]> pay = jdbc.query("SELECT patient_id, amount FROM clinic_payments WHERE id = ? AND tenant_id = ? FOR UPDATE",
                (rs, i) -> new Object[]{rs.getObject(1), rs.getBigDecimal(2)}, paymentId, t);
        if (pay.isEmpty()) throw new ResourceNotFoundException("Payment", paymentId.toString());
        if (pay.get(0)[0] == null) throw new IllegalArgumentException("Only a payment taken from a patient can be handed back.");
        UUID patientId = (UUID) pay.get(0)[0];
        BigDecimal already = jdbc.queryForObject("SELECT COALESCE(SUM(amount), 0) FROM clinic_patient_refunds WHERE tenant_id = ? AND payment_id = ?",
                BigDecimal.class, t, paymentId);
        BigDecimal a = PatientRefundRules.checkAmount(amount, PatientRefundRules.refundable((BigDecimal) pay.get(0)[1], already));
        if (accounting.resolveBankAccountGL(tenant, bankAccountId).isEmpty())
            throw new IllegalArgumentException("The bank account the money left must be linked to a ledger account.");
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO clinic_patient_refunds (id, tenant_id, payment_id, patient_id, amount, bank_account_id, reason, refunded_by) VALUES (?,?,?,?,?,?,?,?)",
                id, t, paymentId, patientId, a, bankAccountId, reason, by);
        audit(t, by, id, "{\"paymentId\":\"" + paymentId + "\",\"amount\":" + a.toPlainString() + "}");
        log.warn("PATIENT REFUND refund={} payment={} amount={} tenant={} by={}", id, paymentId, a, tenant, by);
        return new Refund(id, paymentId, patientId, a, reason, by, Instant.now());
    }

    /**
     * Makes the ledger entry for a refund already recorded. Call it after {@link #refund} has committed. Never throws: a failure is
     * queued in Accounting's posting problems, with the same key a later success closes.
     */
    public void postToLedger(TenantId tenant, UUID refundId) {
        String key = PostingKeys.of("clinic", "patient-refund", refundId);
        try {
            List<Object[]> r = jdbc.query("SELECT payment_id, amount, bank_account_id FROM clinic_patient_refunds WHERE id = ? AND tenant_id = ?",
                    (rs, i) -> new Object[]{rs.getObject(1), rs.getBigDecimal(2), rs.getObject(3)}, refundId, tenant.getValue());
            if (r.isEmpty()) throw new ResourceNotFoundException("Refund", refundId.toString());
            UUID paymentId = (UUID) r.get(0)[0];
            BigDecimal amount = (BigDecimal) r.get(0)[1];
            UUID bankGl = accounting.resolveBankAccountGL(tenant, (UUID) r.get(0)[2]).orElse(null);
            UUID ar = accounting.getAccounts(tenant).stream().filter(a -> MoneyPostingRules.AR_CODE.equals(a.accountCode())).map(a -> a.id()).findFirst().orElse(null);
            String blocker = PatientRefundRules.blocker(ar, bankGl);
            String memo = PatientRefundRules.description(paymentId);
            if (blocker != null) {
                accounting.recordPostingFailure(tenant, key, "Clinic: " + memo, blocker);
                return;
            }
            var lines = PatientRefundRules.lines(amount, ar, bankGl).stream()
                    .map(l -> new CreateJournalEntryRequest.JournalLineRequest(l.accountId(), memo, l.debit(), l.credit())).toList();
            accounting.postOnceOrRecord(tenant, key, new CreateJournalEntryRequest(LocalDate.now(SAST), memo, refundId.toString(), "MANUAL", lines));
        } catch (Exception e) {
            accounting.recordUnexpectedPostingFailure(tenant, key, "Clinic: patient refund", e);
        }
    }

    /** A patient's refunds, newest first. */
    @Transactional(readOnly = true)
    public List<Refund> forPatient(TenantId tenant, UUID patientId) {
        return jdbc.query("SELECT id, payment_id, patient_id, amount, reason, refunded_by, refunded_at FROM clinic_patient_refunds WHERE tenant_id = ? AND patient_id = ? ORDER BY refunded_at DESC, id",
                (rs, i) -> new Refund((UUID) rs.getObject(1), (UUID) rs.getObject(2), (UUID) rs.getObject(3), rs.getBigDecimal(4), rs.getString(5),
                        (UUID) rs.getObject(6), rs.getTimestamp(7).toInstant()), tenant.getValue(), patientId);
    }

    private void audit(UUID tenant, UUID actor, UUID itemId, String json) {
        String name = null;
        try { name = za.co.handyflow.platform.shared.TenantContext.getCurrentUserName(); } catch (RuntimeException ignored) { /* no named user */ }
        jdbc.update("INSERT INTO audit_events (tenant_id, actor_type, actor_id, actor_name, action, item_type, item_id, after_json) VALUES (?, 'STAFF', ?, ?, 'CLINIC_PATIENT_REFUND', 'CLINIC_REFUND', ?, ?::jsonb)",
                tenant, actor, name, itemId, json);
    }
}
