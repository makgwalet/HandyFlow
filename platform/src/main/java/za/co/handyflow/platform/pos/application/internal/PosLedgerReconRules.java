package za.co.handyflow.platform.pos.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Phase 2 / OD-16, step 1: where did each sale's money end up with respect to the ledger? Pure rules, no database.
 * POS posts one journal per closed shift (cash session). A sale reaches the ledger only through its shift, so the answer
 * depends on the shift the sale belongs to and on how the last posting attempt for that shift went.
 */
final class PosLedgerReconRules {
    private PosLedgerReconRules() {}

    enum Bucket {
        POSTED("In the ledger", "The shift's journal was posted."),
        NOTHING_TO_POST("Nothing to post", "The shift netted to zero, so no journal was needed."),
        SKIPPED("Skipped on purpose", "This business has no Accounting, so POS did not post."),
        NOT_YET_DUE("Shift still open", "The shift is not closed yet; its journal is posted when it closes."),
        FAILED("Failed to post", "The last attempt failed. Fix the cause, then use \"Post again\" on the shift."),
        NEVER_ATTEMPTED("Closed, never attempted", "The shift is closed but POS has no record of trying to post it (closed before posting was tracked, or the app stopped between closing and posting)."),
        ACCOUNT_SALES("Sold on account, no invoice", "A sale on account never joins a shift and POS does not raise an invoice for it yet, so its revenue is in no journal and no invoice. Raise the invoice in Invoicing."),
        NO_SHIFT("Not in any shift", "The sale was not attached to a cash shift, so it never reaches the ledger through POS.");

        final String label, explanation;
        Bucket(String label, String explanation) { this.label = label; this.explanation = explanation; }

        /** True when the money is not in the ledger and someone has to act or decide. */
        boolean notInLedger() { return this == FAILED || this == NEVER_ATTEMPTED || this == ACCOUNT_SALES || this == NO_SHIFT; }
    }

    /** Which bucket a sale belongs to, from its shift (null shift = not in any shift). */
    static Bucket classify(boolean hasShift, String shiftStatus, String journalStatus) {
        if (!hasShift) return Bucket.NO_SHIFT;
        if (!"CLOSED".equals(shiftStatus)) return Bucket.NOT_YET_DUE;
        if (journalStatus == null || journalStatus.isBlank()) return Bucket.NEVER_ATTEMPTED;
        return switch (journalStatus) {
            case PosPostingRules.POSTED  -> Bucket.POSTED;
            case PosPostingRules.NOT_DUE -> Bucket.NOTHING_TO_POST;
            case PosPostingRules.SKIPPED -> Bucket.SKIPPED;
            case PosPostingRules.FAILED  -> Bucket.FAILED;
            default                      -> Bucket.NEVER_ATTEMPTED;   // an unknown status is not treated as posted
        };
    }

    /** One grouped row from the database: sales or refunds of one shift and one payment method. */
    record Row(UUID shiftId, String tender, long count, BigDecimal total, BigDecimal vat, boolean refund) {}

    /** {@code confirmedEntry} is the journal number Accounting itself reports for the shift, or null when not asked or none. */
    record Shift(UUID id, String number, String status, String journalStatus, String journalError, String confirmedEntry) {
        Shift(UUID id, String number, String status, String journalStatus, String journalError) { this(id, number, status, journalStatus, journalError, null); }
    }

    record BucketLine(Bucket bucket, int shifts, long salesCount, BigDecimal salesTotal, long refundsCount, BigDecimal refundsTotal, BigDecimal net) {}
    record TenderLine(Bucket bucket, String tender, BigDecimal salesTotal, BigDecimal refundsTotal, BigDecimal net) {}
    /** One payment method within one shift (P7): the POS side of a comparison with card and bank settlements. */
    record ShiftTender(String tender, long salesCount, BigDecimal salesTotal, long refundsCount, BigDecimal refundsTotal, BigDecimal net) {}
    record ShiftLine(UUID id, String number, Bucket bucket, String journalError, String confirmedEntry, long salesCount, BigDecimal salesTotal,
                     long refundsCount, BigDecimal refundsTotal, BigDecimal net, List<ShiftTender> tenders) {}
    record Result(List<BucketLine> buckets, List<TenderLine> tenders, List<ShiftLine> shifts, BigDecimal notInLedgerNet) {}

    static Result build(List<Row> rows, Map<UUID, Shift> shifts) {
        Map<Bucket, Acc> byBucket = new EnumMap<>(Bucket.class);
        Map<String, Acc> byTender = new java.util.TreeMap<>();
        Map<UUID, Acc> byShift = new java.util.LinkedHashMap<>();
        Map<UUID, Map<String, Acc>> byShiftTender = new java.util.HashMap<>();
        Map<Bucket, java.util.Set<UUID>> shiftSets = new EnumMap<>(Bucket.class);

        for (Row r : rows) {
            Shift s = r.shiftId() == null ? null : shifts.get(r.shiftId());
            // A row pointing at a shift we could not read is treated as not attached, never as posted.
            Bucket b = classify(s != null, s == null ? null : s.status(), s == null ? null : s.journalStatus());
            // A sale on account never joins a shift: it is its own line, not mixed into "not in any shift".
            if (s == null && !r.refund() && "ACCOUNT".equals(r.tender())) b = Bucket.ACCOUNT_SALES;
            byBucket.computeIfAbsent(b, k -> new Acc()).add(r);
            byTender.computeIfAbsent(b.name() + "|" + (r.tender() == null ? "?" : r.tender()), k -> new Acc()).add(r);
            if (s != null) {
                byShift.computeIfAbsent(s.id(), k -> new Acc()).add(r);
                byShiftTender.computeIfAbsent(s.id(), k -> new java.util.TreeMap<>())
                        .computeIfAbsent(r.tender() == null ? "?" : r.tender(), k -> new Acc()).add(r);
                shiftSets.computeIfAbsent(b, k -> new java.util.HashSet<>()).add(s.id());
            }
        }

        List<BucketLine> bl = new ArrayList<>();
        BigDecimal notIn = BigDecimal.ZERO;
        for (Bucket b : Bucket.values()) {
            Acc a = byBucket.get(b);
            if (a == null) continue;
            bl.add(new BucketLine(b, shiftSets.getOrDefault(b, java.util.Set.of()).size(), a.salesCount, a.sales, a.refundsCount, a.refunds, a.net()));
            if (b.notInLedger()) notIn = notIn.add(a.net());
        }
        List<TenderLine> tl = new ArrayList<>();
        for (Bucket b : Bucket.values()) {
            for (Map.Entry<String, Acc> e : byTender.entrySet()) {
                if (!e.getKey().startsWith(b.name() + "|")) continue;
                tl.add(new TenderLine(b, e.getKey().substring(b.name().length() + 1), e.getValue().sales, e.getValue().refunds, e.getValue().net()));
            }
        }
        List<ShiftLine> sl = new ArrayList<>();
        for (Map.Entry<UUID, Acc> e : byShift.entrySet()) {
            Shift s = shifts.get(e.getKey());
            Acc a = e.getValue();
            sl.add(new ShiftLine(s.id(), s.number(), classify(true, s.status(), s.journalStatus()), s.journalError(), s.confirmedEntry(),
                    a.salesCount, a.sales, a.refundsCount, a.refunds, a.net(), shiftTenders(byShiftTender.get(s.id()))));
        }
        // Shifts that need action first, then by number, so the list reads from the problems down.
        sl.sort(java.util.Comparator.comparing((ShiftLine x) -> !x.bucket().notInLedger()).thenComparing(x -> x.number() == null ? "" : x.number()));
        return new Result(bl, tl, sl, notIn.setScale(2, RoundingMode.HALF_UP));
    }

    private static List<ShiftTender> shiftTenders(Map<String, Acc> m) {
        List<ShiftTender> out = new ArrayList<>();
        if (m == null) return out;
        for (Map.Entry<String, Acc> e : m.entrySet()) {
            Acc a = e.getValue();
            out.add(new ShiftTender(e.getKey(), a.salesCount, a.sales, a.refundsCount, a.refunds, a.net()));
        }
        return out;
    }

    private static final class Acc {
        long salesCount, refundsCount;
        BigDecimal sales = BigDecimal.ZERO, refunds = BigDecimal.ZERO;
        void add(Row r) {
            BigDecimal t = r.total() == null ? BigDecimal.ZERO : r.total();
            if (r.refund()) { refundsCount += r.count(); refunds = refunds.add(t); }
            else { salesCount += r.count(); sales = sales.add(t); }
        }
        BigDecimal net() { return sales.subtract(refunds).setScale(2, RoundingMode.HALF_UP); }
    }
}
