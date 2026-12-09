package za.co.handyflow.platform.collectionsagency.application.internal;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Pure checks on a portfolio import: each line, duplicates, and whether the batch matches what the client said they sent. */
public final class CollAgencyImportRules {

    private CollAgencyImportRules() {}

    public record Line(int row, String accountReference, String debtorName, BigDecimal amount, String email, String phone,
                       String address, LocalDate debtDate) {}

    /** severity is ERROR (the batch cannot be placed) or WARNING (placed, but worth a look). */
    public record Problem(int row, String severity, String message) {}

    public record Result(int count, BigDecimal total, Integer statedCount, BigDecimal statedTotal, Boolean countMatches,
                         Boolean totalMatches, List<Problem> problems, boolean canPlace) {}

    public static Result check(List<Line> lines, Set<String> alreadyPlacedRefs, Integer statedCount, BigDecimal statedTotal, LocalDate today) {
        List<Problem> problems = new ArrayList<>();
        Map<String, Integer> firstSeen = new HashMap<>();
        BigDecimal total = BigDecimal.ZERO;
        for (Line l : lines) {
            if (l.debtorName() == null || l.debtorName().isBlank()) problems.add(new Problem(l.row(), "ERROR", "The debtor's name is missing."));
            if (l.amount() == null || l.amount().signum() <= 0) problems.add(new Problem(l.row(), "ERROR", "The amount must be more than zero."));
            else total = total.add(l.amount());
            String ref = l.accountReference() == null ? "" : l.accountReference().trim();
            if (ref.isEmpty()) {
                problems.add(new Problem(l.row(), "WARNING", "There is no account reference, so this account cannot be matched to the client's records later."));
            } else {
                String key = ref.toLowerCase();
                Integer first = firstSeen.putIfAbsent(key, l.row());
                if (first != null) problems.add(new Problem(l.row(), "ERROR", "Account reference " + ref + " is already used on row " + first + " of this file."));
                if (alreadyPlacedRefs.contains(key)) problems.add(new Problem(l.row(), "ERROR", "Account reference " + ref + " is already placed for this client."));
            }
            boolean noContact = blank(l.email()) && blank(l.phone()) && blank(l.address());
            if (noContact) problems.add(new Problem(l.row(), "WARNING", "There is no email, phone or address, so the debtor cannot be contacted."));
            if (!blank(l.email()) && !l.email().contains("@")) problems.add(new Problem(l.row(), "WARNING", "The email address does not look right."));
            if (l.debtDate() != null && l.debtDate().isAfter(today)) problems.add(new Problem(l.row(), "WARNING", "The debt date is in the future."));
        }
        Boolean countMatches = statedCount == null ? null : statedCount == lines.size();
        Boolean totalMatches = statedTotal == null ? null : statedTotal.compareTo(total) == 0;
        boolean hasError = problems.stream().anyMatch(p -> "ERROR".equals(p.severity()));
        boolean reconciles = !Boolean.FALSE.equals(countMatches) && !Boolean.FALSE.equals(totalMatches);
        return new Result(lines.size(), total, statedCount, statedTotal, countMatches, totalMatches, problems, !lines.isEmpty() && !hasError && reconciles);
    }

    /** Why the batch cannot be placed on the strength of its stated count and total, or null. */
    public static String reconciliationProblem(int count, BigDecimal total, Integer statedCount, BigDecimal statedTotal) {
        if (statedCount != null && statedCount != count) {
            return "The batch has " + count + " accounts but the client's cover note says " + statedCount + ".";
        }
        if (statedTotal != null && statedTotal.compareTo(total) != 0) {
            return "The batch totals R" + total + " but the client's cover note says R" + statedTotal + ".";
        }
        return null;
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }
}
