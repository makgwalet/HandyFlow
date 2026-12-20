package za.co.handyflow.platform.property.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import za.co.handyflow.platform.accounting.application.AccountingFacade;
import za.co.handyflow.platform.accounting.application.PostingKeys;
import za.co.handyflow.platform.accounting.dto.CreateJournalEntryRequest;
import za.co.handyflow.platform.accounting.dto.CreateJournalEntryRequest.JournalLineRequest;
import za.co.handyflow.platform.property.domain.model.OwnerGlRules;
import za.co.handyflow.platform.property.domain.model.PropertyGlRules;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Posts owner statements to the general ledger (PR-20). Off until the accounts are chosen. Each statement posts once when issued and once
 * when paid, under a fixed key, so a retry can never double-post. A failure never undoes the statement: it is recorded here and queued
 * in Accounting, and "post again" is safe. Accounting stays the authoritative ledger.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PropertyOwnerGlService {

    public record GlSettings(boolean enabled, String payableCode, String commissionCode, String expenseCode, String reclassCode, String vatCode, String rentCode) {}
    public record SaveRequest(boolean enabled, String payableCode, String commissionCode, String expenseCode, String reclassCode) {}
    public record PostRow(String event, String status, String message, java.time.OffsetDateTime at) {}

    private final JdbcTemplate jdbc;
    private final LedgerService ledger;
    private final AccountingFacade accounting;

    // ── Settings ────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public GlSettings settings(TenantId t) {
        var s = ledger.settings(t);
        List<GlSettings> r = jdbc.query("SELECT enabled, payable_code, commission_code, expense_code, reclass_code FROM property_owner_gl WHERE tenant_id = ?",
                (rs, i) -> new GlSettings(rs.getBoolean(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), s.vatAccountCode(), s.rentAccountCode()), t.getValue());
        return r.isEmpty() ? new GlSettings(false, null, null, null, null, s.vatAccountCode(), s.rentAccountCode()) : r.get(0);
    }

    @Transactional
    public GlSettings save(TenantId t, SaveRequest req, UUID user) {
        var s = ledger.settings(t);
        OwnerGlRules.Codes codes = new OwnerGlRules.Codes(clean(req.payableCode()), clean(req.commissionCode()), clean(req.expenseCode()), s.vatAccountCode(),
                clean(req.reclassCode()) == null ? s.rentAccountCode() : clean(req.reclassCode()));
        if (req.enabled()) {
            String problem = OwnerGlRules.problem(codes);
            if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "OWNER_GL");
            Map<String, UUID> chart = chart(t);
            for (String c : List.of(codes.payable(), codes.commission(), codes.expense(), codes.vat(), codes.reclass()))
                if (!chart.containsKey(c)) throw new HandyFlowException("Account " + c + " is not in your chart of accounts.", HttpStatus.BAD_REQUEST, "OWNER_GL");
        }
        jdbc.update("""
                INSERT INTO property_owner_gl (tenant_id, enabled, payable_code, commission_code, expense_code, reclass_code, updated_by) VALUES (?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (tenant_id) DO UPDATE SET enabled = EXCLUDED.enabled, payable_code = EXCLUDED.payable_code, commission_code = EXCLUDED.commission_code,
                       expense_code = EXCLUDED.expense_code, reclass_code = EXCLUDED.reclass_code, updated_at = now(), updated_by = EXCLUDED.updated_by
                """, t.getValue(), req.enabled(), codes.payable(), codes.commission(), codes.expense(), clean(req.reclassCode()), user);
        return settings(t);
    }

    // ── Posting ─────────────────────────────────────────────────────────────

    /** Called when a statement is issued. Runs after the statement is saved, and never throws: the statement stands whatever happens here. */
    public void onIssued(TenantId t, UUID statementId) {
        afterCommit(() -> { try { post(t, statementId, "ISSUE", null, false); }
            catch (RuntimeException e) { log.error("[Property] Owner statement {} issue journal failed: {}", statementId, e.getMessage(), e); } });
    }

    /** Called when a statement is marked paid. Same rules as onIssued. */
    public void onPaid(TenantId t, UUID statementId, UUID bankAccountId) {
        afterCommit(() -> { try { post(t, statementId, "PAID", bankAccountId, false); }
            catch (RuntimeException e) { log.error("[Property] Owner statement {} paid journal failed: {}", statementId, e.getMessage(), e); } });
    }

    private static void afterCommit(Runnable r) {
        if (TransactionSynchronizationManager.isSynchronizationActive())
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() { @Override public void afterCommit() { r.run(); } });
        else r.run();
    }

    /** Post again after a failure (for example a missing account or bank). Safe: the key stops a second journal. */
    @Transactional
    public List<PostRow> retry(TenantId t, UUID statementId, String event, UUID bankAccountId) {
        String ev = event == null ? "" : event.toUpperCase();
        if (!ev.equals("ISSUE") && !ev.equals("PAID")) throw new HandyFlowException("Say which journal: ISSUE or PAID.", HttpStatus.BAD_REQUEST, "EVENT");
        post(t, statementId, ev, bankAccountId, true);
        return posts(t, statementId);
    }

    @Transactional(readOnly = true)
    public List<PostRow> posts(TenantId t, UUID statementId) {
        return jdbc.query("SELECT event, status, message, created_at FROM property_owner_gl_posts WHERE statement_id = ? AND tenant_id = ? ORDER BY created_at DESC",
                (rs, i) -> new PostRow(rs.getString(1), rs.getString(2), rs.getString(3), rs.getObject(4, java.time.OffsetDateTime.class)), statementId, t.getValue());
    }

    /** Used by the back-fill run. Same rules and same key as a live post, so it can never double-post. Returns POSTED, FAILED, SKIPPED or null (nothing recorded). */
    public String postForBackfill(TenantId t, UUID statementId, String event, UUID bankId) {
        post(t, statementId, event, bankId, false);
        List<String> last = jdbc.queryForList("SELECT status FROM property_owner_gl_posts WHERE statement_id = ? AND event = ? AND tenant_id = ? ORDER BY created_at DESC LIMIT 1",
                String.class, statementId, event, t.getValue());
        return last.isEmpty() ? null : last.get(0);
    }

    private void post(TenantId t, UUID id, String event, UUID bankId, boolean manual) {
        GlSettings g = settings(t);
        String key = PostingKeys.of("property", "owner-statement-" + event.toLowerCase(), id);
        if (!g.enabled()) { if (manual) throw new HandyFlowException("Turn on owner statement posting in the Property settings first.", HttpStatus.CONFLICT, "OWNER_GL_OFF"); return; }
        List<Map<String, Object>> found = jdbc.queryForList("""
                SELECT s.status, s.number, s.collected, s.commission_excl, s.commission_vat, s.expenses, s.payout, s.paid_on, s.issued_at, o.name
                  FROM property_owner_statements s JOIN property_owners o ON o.id = s.owner_id WHERE s.id = ? AND s.tenant_id = ?""", id, t.getValue());
        if (found.isEmpty()) throw new ResourceNotFoundException("Statement", id.toString());
        Map<String, Object> s = found.get(0);
        String status = (String) s.get("status");
        if ("ISSUE".equals(event) && "DRAFT".equals(status)) throw new HandyFlowException("A draft statement is not posted.", HttpStatus.CONFLICT, "DRAFT");
        if ("PAID".equals(event) && !"PAID".equals(status)) throw new HandyFlowException("The statement has not been paid yet.", HttpStatus.CONFLICT, "NOT_PAID");
        if (alreadyPosted(id, event)) { if (manual) throw new HandyFlowException("That journal is already posted.", HttpStatus.CONFLICT, "POSTED"); return; }

        OwnerGlRules.Codes codes = new OwnerGlRules.Codes(g.payableCode(), g.commissionCode(), g.expenseCode(), g.vatCode(), g.reclassCode() == null || g.reclassCode().isBlank() ? g.rentCode() : g.reclassCode());
        String number = String.valueOf(s.get("number")), owner = String.valueOf(s.get("name"));
        String text = ("ISSUE".equals(event) ? "Owner statement " : "Owner paid, statement ") + number + " · " + owner;
        List<PropertyGlRules.Line> lines = "ISSUE".equals(event)
                ? OwnerGlRules.issueLines((BigDecimal) s.get("collected"), (BigDecimal) s.get("commission_excl"), (BigDecimal) s.get("commission_vat"), (BigDecimal) s.get("expenses"), codes)
                : OwnerGlRules.paidLines((BigDecimal) s.get("payout"), codes);
        if (lines.isEmpty()) { record(t, id, event, key, "SKIPPED", "Nothing to post (all amounts are zero)."); return; }

        Map<String, UUID> chart = chart(t);
        List<JournalLineRequest> out = new ArrayList<>();
        for (PropertyGlRules.Line l : lines) {
            UUID account;
            if (PropertyGlRules.BANK.equals(l.account())) {
                UUID bank = bankId != null ? bankId : onlyBank(t);
                account = bank == null ? null : accounting.resolveBankAccountGL(t, bank).orElse(null);
                if (account == null) { fail(t, id, event, key, text, "Choose the bank account the owner was paid from."); return; }
            } else {
                account = chart.get(l.account());
                if (account == null) { fail(t, id, event, key, text, "Account " + l.account() + " is not in the chart of accounts."); return; }
            }
            out.add(l.debit() ? new JournalLineRequest(account, text, l.amount(), null) : new JournalLineRequest(account, text, null, l.amount()));
        }
        LocalDate date = "PAID".equals(event) && s.get("paid_on") != null ? ((Date) s.get("paid_on")).toLocalDate()
                : "ISSUE".equals(event) && s.get("issued_at") != null ? ((java.sql.Timestamp) s.get("issued_at")).toLocalDateTime().toLocalDate() : LocalDate.now();
        try {
            accounting.postOnceOrRecord(t, key, new CreateJournalEntryRequest(date, text, id.toString(), "MANUAL", out));
            record(t, id, event, key, "POSTED", null);
        } catch (Exception e) {
            fail(t, id, event, key, text, e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
        }
    }

    private boolean alreadyPosted(UUID id, String event) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM property_owner_gl_posts WHERE statement_id = ? AND event = ? AND status = 'POSTED'", Integer.class, id, event);
        return n != null && n > 0;
    }

    private void fail(TenantId t, UUID id, String event, String key, String summary, String why) {
        log.warn("[Property] Owner statement journal not posted ({} {}): {}", event, id, why);
        try { accounting.recordPostingFailure(t, key, summary, why); } catch (Exception ignore) { /* already logged */ }
        record(t, id, event, key, "FAILED", why);
    }

    private void record(TenantId t, UUID id, String event, String key, String status, String message) {
        jdbc.update("INSERT INTO property_owner_gl_posts (id, tenant_id, statement_id, event, posting_key, status, message) VALUES (?, ?, ?, ?, ?, ?, ?)",
                UUID.randomUUID(), t.getValue(), id, event, key, status, message == null ? null : message.length() > 400 ? message.substring(0, 400) : message);
    }

    private UUID onlyBank(TenantId t) {
        try {
            var list = accounting.getBankAccounts(t);
            return list != null && list.size() == 1 ? list.get(0).id() : null;
        } catch (Exception e) { return null; }
    }

    private Map<String, UUID> chart(TenantId t) {
        Map<String, UUID> m = new HashMap<>();
        accounting.getAccounts(t).forEach(a -> m.put(a.accountCode(), a.id()));
        return m;
    }

    private static String clean(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
