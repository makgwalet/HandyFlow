package za.co.handyflow.platform.collectionsagency.application.internal;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Pure rules for agency strategies. A strategy applies to open accounts in a balance and days-since-placement band and lists steps by days since placement.
 * The latest step that has fallen due and was not yet handled is SUGGESTED to a collector; earlier unhandled ones are passed over. Nothing here sends or changes anything.
 */
public final class CollAgencyStrategyRules {
    private CollAgencyStrategyRules() {}

    public static final Set<String> ACTIONS = Set.of("CALL", "SEND_REMINDER", "SEND_DEMAND", "ESCALATE_TO_CLIENT", "REVIEW_RETURN", "OTHER");
    public static final int MAX_STEPS = 12;

    public record Step(UUID id, int afterDays, String action, String instruction) {}
    public record Strategy(UUID id, String name, int priority, BigDecimal minBalance, BigDecimal maxBalance, Integer minDays, Integer maxDays, int quietDays, List<Step> steps) {}
    public record Decision(Step suggest, List<Step> passedOver) {}

    public static String problem(String name, int priority, BigDecimal minBalance, BigDecimal maxBalance, Integer minDays, Integer maxDays, int quietDays, List<Step> steps) {
        if (name == null || name.isBlank()) return "Give the strategy a name.";
        if (name.trim().length() > 100) return "The name is too long.";
        if (priority < 1 || priority > 999) return "Order must be between 1 and 999.";
        if (minBalance != null && minBalance.signum() < 0) return "The smallest balance cannot be negative.";
        if (minBalance != null && maxBalance != null && maxBalance.compareTo(minBalance) < 0) return "The largest balance is below the smallest.";
        if (minDays != null && minDays < 0) return "Days cannot be negative.";
        if (minDays != null && maxDays != null && maxDays < minDays) return "The most days is below the fewest.";
        if (quietDays < 0 || quietDays > 30) return "Days to wait after contact must be 0 to 30.";
        if (steps == null || steps.isEmpty()) return "Add at least one step.";
        if (steps.size() > MAX_STEPS) return "At most " + MAX_STEPS + " steps.";
        Set<Integer> days = new HashSet<>();
        for (Step s : steps) {
            if (!ACTIONS.contains(s.action())) return "Choose an action for every step.";
            if (s.afterDays() < 0 || s.afterDays() > 730) return "Days for a step must be 0 to 730.";
            if (!days.add(s.afterDays())) return "Two steps start on the same day (" + s.afterDays() + ").";
            if (s.instruction() != null && s.instruction().length() > 300) return "A step's instruction is too long (300 characters).";
        }
        return null;
    }

    public static long daysSincePlaced(LocalDate placed, LocalDate today) {
        return placed == null ? 0 : Math.max(0, ChronoUnit.DAYS.between(placed, today));
    }

    public static boolean matches(Strategy s, BigDecimal balance, long days) {
        if (s.minBalance() != null && balance.compareTo(s.minBalance()) < 0) return false;
        if (s.maxBalance() != null && balance.compareTo(s.maxBalance()) > 0) return false;
        if (s.minDays() != null && days < s.minDays()) return false;
        if (s.maxDays() != null && days > s.maxDays()) return false;
        return true;
    }

    /** The first matching strategy in order (lowest order number, then name). */
    public static Strategy pick(List<Strategy> strategies, BigDecimal balance, long days) {
        return strategies.stream().sorted(Comparator.comparingInt(Strategy::priority).thenComparing(Strategy::name))
                .filter(s -> matches(s, balance, days)).findFirst().orElse(null);
    }

    /** Why an account is left alone right now, or null when a step may be suggested. A broken promise does not hold a step back; an open one does. */
    public static String skipReason(boolean disputeOpen, LocalDate promisedDate, boolean paidSincePromise, LocalDate lastContact, int quietDays, LocalDate today) {
        if (disputeOpen) return "A dispute is open.";
        if (promisedDate != null && !paidSincePromise && !promisedDate.isBefore(today)) return "A promise to pay is open until " + promisedDate + ".";
        if (lastContact != null) {
            long since = ChronoUnit.DAYS.between(lastContact, today);
            if (since < quietDays) return "The debtor was contacted " + since + " day(s) ago.";
        }
        return null;
    }

    /** Steps whose day has come and that were not handled: the latest is suggested, earlier ones are passed over. */
    public static Decision decide(List<Step> steps, long days, Set<UUID> handled) {
        List<Step> due = new ArrayList<>();
        for (Step s : steps) if (s.afterDays() <= days && !handled.contains(s.id())) due.add(s);
        due.sort(Comparator.comparingInt(Step::afterDays));
        if (due.isEmpty()) return new Decision(null, List.of());
        return new Decision(due.get(due.size() - 1), due.subList(0, due.size() - 1));
    }

    public static String title(Step step, String debtor, long days) {
        String what = switch (step.action()) {
            case "CALL" -> "Call";
            case "SEND_REMINDER" -> "Send reminder";
            case "SEND_DEMAND" -> "Send formal demand";
            case "ESCALATE_TO_CLIENT" -> "Report to the creditor client";
            case "REVIEW_RETURN" -> "Review for return to the client";
            default -> "Follow up";
        };
        String t = what + ": " + debtor + " (" + days + " days since placement)";
        if (step.instruction() != null && !step.instruction().isBlank()) t += ". " + step.instruction().trim();
        return t.length() > 480 ? t.substring(0, 480) : t;
    }
}
