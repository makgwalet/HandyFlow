package za.co.handyflow.platform.property.domain.model;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Pure rules for inspection reports: the condition scale, comparing move-out with move-in, photo numbers. No database, no framework. */
public final class InspectionRules {

    private InspectionRules() {}

    /** Best to worst. NA means "not there / not applicable" and is never counted as worse. */
    public enum Condition {
        GOOD("Good", "ok", 0), FAIR("Fair", "warn", 1), POOR("Poor", "bad", 2), DAMAGED("Damaged", "bad", 3), NA("N/A", "neutral", -1);
        public final String label; public final String tone; public final int rank;
        Condition(String label, String tone, int rank) { this.label = label; this.tone = tone; this.rank = rank; }
        public static Condition parse(String s) {
            if (s == null || s.isBlank()) throw new IllegalArgumentException("Condition is needed");
            try { return valueOf(s.trim().toUpperCase(Locale.ROOT).replace("/", "")); }
            catch (IllegalArgumentException e) { throw new IllegalArgumentException("Condition must be GOOD, FAIR, POOR, DAMAGED or NA"); }
        }
    }

    public record Item(String room, String item, Condition condition, String notes, BigDecimal estCost) {}

    /** One line of the comparison. before is null when the item was not on the move-in report. */
    public record Compared(Item now, Condition before, boolean worse) {}

    public static String itemKey(String room, String item) { return (room == null ? "" : room.trim().toLowerCase(Locale.ROOT)) + "|" + (item == null ? "" : item.trim().toLowerCase(Locale.ROOT)); }

    /** Matches each move-out item with the move-in item of the same room and name. "Worse" means a lower rank than at move-in. An item not on the move-in report is not called worse. */
    public static List<Compared> compare(List<Item> moveIn, List<Item> now) {
        Map<String, Condition> before = new LinkedHashMap<>();
        for (Item i : moveIn) before.put(itemKey(i.room(), i.item()), i.condition());
        List<Compared> out = new ArrayList<>();
        for (Item n : now) {
            Condition b = before.get(itemKey(n.room(), n.item()));
            boolean worse = b != null && b.rank >= 0 && n.condition().rank > b.rank;
            out.add(new Compared(n, b, worse));
        }
        return out;
    }

    /** Estimated cost to restore: only items that got worse count (fair wear and tear is left out). Without a comparison (move-in, routine) every poor or damaged item counts. */
    public static BigDecimal totalCost(List<Compared> rows, boolean compare) {
        BigDecimal t = BigDecimal.ZERO;
        for (Compared c : rows) {
            boolean counts = compare ? c.worse() : c.now().condition().rank >= Condition.POOR.rank;
            if (counts && c.now().estCost() != null) t = t.add(c.now().estCost());
        }
        return t.setScale(2, java.math.RoundingMode.HALF_UP);
    }

    /** Items that need attention, worst first: got worse (compare) or poor/damaged (no compare). */
    public static List<Compared> attention(List<Compared> rows, boolean compare) {
        List<Compared> l = new ArrayList<>();
        for (Compared c : rows) if (compare ? c.worse() : c.now().condition().rank >= Condition.POOR.rank) l.add(c);
        l.sort((a, b) -> Integer.compare(b.now().condition().rank, a.now().condition().rank));
        return l;
    }

    /** P1, P2, ... by position. */
    public static String photoRef(int number) { return "P" + number; }

    /** Cuts a list into rows of n (the PDF prints four photos a row). */
    public static <T> List<List<T>> rows(List<T> all, int n) {
        List<List<T>> out = new ArrayList<>();
        for (int i = 0; i < all.size(); i += n) out.add(new ArrayList<>(all.subList(i, Math.min(all.size(), i + n))));
        return out;
    }

    /** A signed report is locked. Only a draft can be changed. */
    public static boolean editable(String status) { return "DRAFT".equals(status); }
}
