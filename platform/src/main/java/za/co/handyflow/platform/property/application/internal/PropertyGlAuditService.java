package za.co.handyflow.platform.property.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.accounting.application.PostedLinesReader;
import za.co.handyflow.platform.accounting.application.PostedLinesReader.PostedLine;
import za.co.handyflow.platform.property.dto.LedgerDtos.SettingsResponse;
import za.co.handyflow.platform.property.domain.model.GlAuditRules;
import za.co.handyflow.platform.property.domain.model.GlAuditRules.Actual;
import za.co.handyflow.platform.property.domain.model.PropertyGlRules;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;

/**
 * The Property GL audit (PR-17): the dry run that comes before any re-post. It compares, for every Property ledger transaction, the journal
 * Accounting holds with the journal the rules would post today, and reports the differences. It changes no journal and no ledger row.
 * Account codes are today's settings; if a tenant changed its codes since, those show as differences too and the reviewer decides.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PropertyGlAuditService {

    private final JdbcTemplate jdbc;
    private final LedgerService ledger;
    private final PostedLinesReader reader;

    public record Item(UUID txId, String txType, String chargeType, LocalDate txDate, String issue, String sourceKey, String entryNumber, String entryStatus,
                       String original, String proposed, BigDecimal amount) {}
    public record AccountEffect(String account, BigDecimal original, BigDecimal proposed) {}
    public record Run(UUID id, String status, int checked, int matching, int differing, int missing, int duplicates, int orphans, LocalDate earliest, LocalDate latest,
                      BigDecimal originalDebit, BigDecimal proposedDebit, List<AccountEffect> accountEffect, String codesUsed, Instant createdAt,
                      LocalDate confirmedFrom, LocalDate confirmedTo, Instant confirmedAt, String confirmNote) {}

    private record Tx(UUID id, UUID leaseId, String type, String chargeType, LocalDate date, BigDecimal excl, BigDecimal vat, BigDecimal gross, String originalType) {}

    @Transactional
    public Run dryRun(TenantId t, UUID user) {
        SettingsResponse s = ledger.settings(t);
        PropertyGlRules.Codes codes = new PropertyGlRules.Codes(s.arAccountCode(), s.rentAccountCode(), s.otherIncomeCode(), s.vatAccountCode(), s.depositAccountCode());

        List<Tx> txs = jdbc.query("""
                SELECT x.id, x.lease_id, x.tx_type, x.charge_type, x.tx_date, x.amount_excl, x.vat_amount, x.amount, o.tx_type
                  FROM lease_transactions x LEFT JOIN lease_transactions o ON o.id = x.reverses_id
                 WHERE x.tenant_id = ? ORDER BY x.tx_date, x.created_at
                """, (rs, i) -> new Tx((UUID) rs.getObject(1), (UUID) rs.getObject(2), rs.getString(3), rs.getString(4), rs.getDate(5).toLocalDate(),
                rs.getBigDecimal(6), rs.getBigDecimal(7), rs.getBigDecimal(8), rs.getString(9)), t.getValue());

        Map<String, List<PostedLine>> byKey = new LinkedHashMap<>();
        for (PostedLine l : reader.byKeyPrefix(t, "property:tx-")) byKey.computeIfAbsent(l.sourceKey() + "|" + l.entryId(), k -> new ArrayList<>()).add(l);
        // key -> journals (an entry is one group of lines)
        Map<String, List<List<PostedLine>>> journalsByKey = new HashMap<>();
        for (var e : byKey.entrySet()) journalsByKey.computeIfAbsent(e.getValue().get(0).sourceKey(), k -> new ArrayList<>()).add(e.getValue());

        List<Item> items = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        int matching = 0;
        Map<String, BigDecimal[]> effect = new TreeMap<>();
        BigDecimal origDebit = BigDecimal.ZERO, propDebit = BigDecimal.ZERO;

        for (Tx x : txs) {
            String kind = x.type();
            String key = "property:tx-" + kind.toLowerCase() + ":" + x.id();
            seen.add(key);
            boolean reversal = "REVERSAL".equals(kind);
            String original = reversal ? x.originalType() : kind;
            if (original == null) continue;   // a reversal whose original is gone: nothing to compare against
            List<PropertyGlRules.Line> exp = PropertyGlRules.lines(original, reversal, x.chargeType(), x.excl(), x.vat(), x.gross(), codes);
            List<List<PostedLine>> live = new ArrayList<>();
            for (List<PostedLine> j : journalsByKey.getOrDefault(key, List.of())) if (GlAuditRules.isLive(j.get(0).status())) live.add(j);

            if (live.isEmpty()) {
                items.add(new Item(x.id(), kind, x.chargeType(), x.date(), "MISSING", key, null, null, null, GlAuditRules.describeExpected(exp), x.gross()));
            } else if (live.size() > 1) {
                items.add(new Item(x.id(), kind, x.chargeType(), x.date(), "DUPLICATE", key, live.get(0).get(0).entryNumber(), live.get(0).get(0).status(),
                        live.size() + " live journals for one transaction", GlAuditRules.describeExpected(exp), x.gross()));
            } else {
                List<PostedLine> j = live.get(0);
                List<Actual> act = j.stream().map(l -> new Actual(l.accountCode(), l.debit(), l.credit())).toList();
                if (GlAuditRules.matches(exp, act)) { matching++; continue; }
                items.add(new Item(x.id(), kind, x.chargeType(), x.date(), "DIFFERENT", key, j.get(0).entryNumber(), j.get(0).status(),
                        GlAuditRules.describeActual(act), GlAuditRules.describeExpected(exp), x.gross()));
                String bankCode = act.stream().map(Actual::account).filter(c -> !c.equals(codes.ar()) && !c.equals(codes.rent()) && !c.equals(codes.other()) && !c.equals(codes.vat()) && !c.equals(codes.deposit())).findFirst().orElse(null);
                for (Actual a : act) {
                    BigDecimal[] e = effect.computeIfAbsent(a.account(), k -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
                    e[0] = e[0].add(a.isDebit() ? a.amount() : a.amount().negate());
                    if (a.isDebit()) origDebit = origDebit.add(a.amount());
                }
                for (PropertyGlRules.Line l : exp) {
                    String code = PropertyGlRules.BANK.equals(l.account()) ? (bankCode == null ? "BANK" : bankCode) : l.account();
                    BigDecimal[] e = effect.computeIfAbsent(code, k -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
                    e[1] = e[1].add(l.debit() ? l.amount() : l.amount().negate());
                    if (l.debit()) propDebit = propDebit.add(l.amount());
                }
            }
        }
        // journals under a Property key whose transaction does not exist (live ones only)
        for (var e : journalsByKey.entrySet()) {
            if (seen.contains(e.getKey())) continue;
            for (List<PostedLine> j : e.getValue()) {
                if (!GlAuditRules.isLive(j.get(0).status())) continue;
                items.add(new Item(null, null, null, j.get(0).entryDate(), "ORPHAN", e.getKey(), j.get(0).entryNumber(), j.get(0).status(),
                        GlAuditRules.describeActual(j.stream().map(l -> new Actual(l.accountCode(), l.debit(), l.credit())).toList()), null, null));
            }
        }

        int differing = count(items, "DIFFERENT"), missing = count(items, "MISSING"), dups = count(items, "DUPLICATE"), orphans = count(items, "ORPHAN");
        LocalDate earliest = items.stream().filter(i -> !"ORPHAN".equals(i.issue())).map(Item::txDate).min(Comparator.naturalOrder()).orElse(null);
        LocalDate latest = items.stream().filter(i -> !"ORPHAN".equals(i.issue())).map(Item::txDate).max(Comparator.naturalOrder()).orElse(null);
        List<AccountEffect> fx = new ArrayList<>();
        effect.forEach((k, v) -> fx.add(new AccountEffect(k, v[0], v[1])));

        jdbc.update("UPDATE property_gl_repost_runs SET status = 'SUPERSEDED' WHERE tenant_id = ? AND status <> 'SUPERSEDED'", t.getValue());
        UUID runId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO property_gl_repost_runs (id, tenant_id, checked, matching, differing, missing, duplicates, orphans, earliest_date, latest_date,
                                                     original_debit, proposed_debit, account_effect, codes_used, created_by)
                VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                """, runId, t.getValue(), txs.size(), matching, differing, missing, dups, orphans,
                earliest == null ? null : Date.valueOf(earliest), latest == null ? null : Date.valueOf(latest), origDebit, propDebit,
                effectJson(fx), "receivables " + codes.ar() + ", rent " + codes.rent() + ", other income " + codes.other() + ", VAT " + codes.vat() + ", deposits " + codes.deposit(), user);
        for (Item i : items) {
            jdbc.update("""
                    INSERT INTO property_gl_repost_items (run_id, tenant_id, tx_id, tx_type, charge_type, tx_date, source_key, issue, entry_number, entry_status, original, proposed, amount)
                    VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)
                    """, runId, t.getValue(), i.txId(), i.txType(), i.chargeType(), i.txDate() == null ? null : Date.valueOf(i.txDate()), i.sourceKey(), i.issue(),
                    i.entryNumber(), i.entryStatus(), i.original(), i.proposed(), i.amount());
        }
        log.info("[Property] GL audit tenant={} checked={} differing={} missing={} duplicates={} orphans={}", t.getValue(), txs.size(), differing, missing, dups, orphans);
        return get(t, runId);
    }

    private static int count(List<Item> items, String issue) { return (int) items.stream().filter(i -> issue.equals(i.issue())).count(); }

    private static String effectJson(List<AccountEffect> fx) {
        StringBuilder b = new StringBuilder("[");
        for (int i = 0; i < fx.size(); i++) {
            AccountEffect e = fx.get(i);
            if (i > 0) b.append(',');
            b.append("{\"account\":\"").append(e.account().replace("\"", "")).append("\",\"original\":").append(e.original().toPlainString()).append(",\"proposed\":").append(e.proposed().toPlainString()).append('}');
        }
        return b.append(']').toString();
    }

    private static List<AccountEffect> parseEffect(String json) {
        List<AccountEffect> out = new ArrayList<>();
        if (json == null) return out;
        var m = java.util.regex.Pattern.compile("\\{\"account\":\"([^\"]*)\",\"original\":(-?[0-9.]+),\"proposed\":(-?[0-9.]+)\\}").matcher(json);
        while (m.find()) out.add(new AccountEffect(m.group(1), new BigDecimal(m.group(2)), new BigDecimal(m.group(3))));
        return out;
    }

    @Transactional(readOnly = true)
    public Run get(TenantId t, UUID id) {
        var r = jdbc.query("""
                SELECT id, status, checked, matching, differing, missing, duplicates, orphans, earliest_date, latest_date, original_debit, proposed_debit,
                       account_effect, codes_used, created_at, confirmed_from, confirmed_to, confirmed_at, confirm_note
                  FROM property_gl_repost_runs WHERE id = ? AND tenant_id = ?
                """, (rs, i) -> new Run((UUID) rs.getObject(1), rs.getString(2), rs.getInt(3), rs.getInt(4), rs.getInt(5), rs.getInt(6), rs.getInt(7), rs.getInt(8),
                local(rs.getDate(9)), local(rs.getDate(10)), rs.getBigDecimal(11), rs.getBigDecimal(12), parseEffect(rs.getString(13)), rs.getString(14),
                rs.getTimestamp(15).toInstant(), local(rs.getDate(16)), local(rs.getDate(17)), rs.getTimestamp(18) == null ? null : rs.getTimestamp(18).toInstant(), rs.getString(19)),
                id, t.getValue());
        if (r.isEmpty()) throw new ResourceNotFoundException("GL audit run", id.toString());
        return r.get(0);
    }

    @Transactional(readOnly = true)
    public List<Run> list(TenantId t) {
        List<UUID> ids = jdbc.queryForList("SELECT id FROM property_gl_repost_runs WHERE tenant_id = ? ORDER BY created_at DESC LIMIT 20", UUID.class, t.getValue());
        List<Run> out = new ArrayList<>();
        for (UUID id : ids) out.add(get(t, id));
        return out;
    }

    @Transactional(readOnly = true)
    public List<Item> items(TenantId t, UUID runId, int limit) {
        get(t, runId);
        return jdbc.query("""
                SELECT tx_id, tx_type, charge_type, tx_date, issue, source_key, entry_number, entry_status, original, proposed, amount
                  FROM property_gl_repost_items WHERE run_id = ? AND tenant_id = ? ORDER BY tx_date NULLS LAST, source_key LIMIT ?
                """, (rs, i) -> new Item((UUID) rs.getObject(1), rs.getString(2), rs.getString(3), local(rs.getDate(4)), rs.getString(5), rs.getString(6), rs.getString(7),
                rs.getString(8), rs.getString(9), rs.getString(10), rs.getBigDecimal(11)), runId, t.getValue(), limit);
    }

    /** A reviewer who is not the person who ran the audit (an administrator may do both) confirms the date range to re-post. Nothing is re-posted here. */
    @Transactional
    public Run confirm(TenantId t, UUID runId, LocalDate from, LocalDate to, String note, UUID user, boolean admin) {
        Run r = get(t, runId);
        if (!"DRY_RUN".equals(r.status())) throw new HandyFlowException("Only the latest audit that has not been confirmed can be confirmed.", HttpStatus.CONFLICT, "GL_RUN_STATE");
        UUID creator = jdbc.queryForList("SELECT created_by FROM property_gl_repost_runs WHERE id = ?", UUID.class, runId).stream().findFirst().orElse(null);
        if (!admin && user != null && user.equals(creator)) throw new HandyFlowException("Someone other than the person who ran the audit must confirm it.", HttpStatus.BAD_REQUEST, "GL_SAME_PERSON");
        String problem = GlAuditRules.rangeProblem(from, to, r.earliest(), r.latest());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "GL_RANGE");
        if (note == null || note.trim().length() < 5) throw new HandyFlowException("Write a short note saying what you reviewed.", HttpStatus.BAD_REQUEST, "GL_NOTE");
        jdbc.update("UPDATE property_gl_repost_runs SET status = 'RANGE_CONFIRMED', confirmed_from = ?, confirmed_to = ?, confirmed_by = ?, confirmed_at = now(), confirm_note = ? WHERE id = ? AND tenant_id = ?",
                Date.valueOf(from), Date.valueOf(to), user, note.trim(), runId, t.getValue());
        return get(t, runId);
    }

    public String csv(TenantId t, UUID runId) {
        StringBuilder b = new StringBuilder("Date,Type,Charge type,Issue,Journal,Journal status,Amount,Posted as,Would post today as\n");
        for (Item i : items(t, runId, 100000))
            b.append(cell(i.txDate())).append(',').append(cell(i.txType())).append(',').append(cell(i.chargeType())).append(',').append(cell(i.issue())).append(',')
                    .append(cell(i.entryNumber())).append(',').append(cell(i.entryStatus())).append(',').append(cell(i.amount())).append(',').append(cell(i.original())).append(',').append(cell(i.proposed())).append('\n');
        return b.toString();
    }

    private static String cell(Object o) {
        if (o == null) return "";
        String s = o.toString().replace("\"", "\"\"");
        if (!s.isEmpty() && "=+-@".indexOf(s.charAt(0)) >= 0 && !(o instanceof BigDecimal)) s = "'" + s;   // a spreadsheet must not run it as a formula
        return s.contains(",") || s.contains("\n") || s.contains("\"") || s.contains(";") ? "\"" + s + "\"" : s;
    }

    private static LocalDate local(Date d) { return d == null ? null : d.toLocalDate(); }
}
