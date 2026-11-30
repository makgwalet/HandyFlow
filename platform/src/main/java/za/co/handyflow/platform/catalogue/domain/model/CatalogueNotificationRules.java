package za.co.handyflow.platform.catalogue.domain.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** The words of the approval alerts, and who is left out of them. No prices are repeated in an item alert. */
public final class CatalogueNotificationRules {
    private CatalogueNotificationRules() {}

    public record Text(String title, String message) {}

    /** What a price approver reads: which item, and the change in one line (already worded by PricingRules.describe). */
    public static Text priceWaiting(String itemName, String changeLine) {
        return new Text("Price change waiting: " + name(itemName), name(itemName) + " has a price change waiting for your decision. " + clean(changeLine));
    }

    public static Text priceDecided(boolean approved, String itemName, String changeLine, String note) {
        String verb = approved ? "approved" : "rejected";
        return new Text("Price change " + verb + ": " + name(itemName),
                "Your price change for " + name(itemName) + " was " + verb + ". " + clean(changeLine) + (note == null || note.isBlank() ? "" : " Note: " + note.trim()));
    }

    public static Text itemWaiting(String itemName, String note) {
        return new Text("Item waiting for approval: " + name(itemName),
                name(itemName) + " has been submitted for approval." + (note == null || note.isBlank() ? "" : " Note: " + note.trim()));
    }

    public static Text itemDecided(boolean approved, String itemName, String note) {
        String verb = approved ? "approved and is now active" : "rejected";
        return new Text("Item " + (approved ? "approved" : "rejected") + ": " + name(itemName),
                name(itemName) + " was " + verb + "." + (note == null || note.isBlank() ? "" : " Note: " + note.trim()));
    }

    public static final int DIGEST_LINES = 10;

    /** The daily digest of scheduled prices that took effect: one line each, the first few, then "and N more". */
    public static Text pricesApplied(List<String> lines) {
        int n = lines.size();
        StringBuilder sb = new StringBuilder(n == 1 ? "A scheduled price change took effect:" : n + " scheduled price changes took effect:");
        for (int i = 0; i < Math.min(n, DIGEST_LINES); i++) sb.append("\n- ").append(clean(lines.get(i)));
        if (n > DIGEST_LINES) sb.append("\n...and ").append(n - DIGEST_LINES).append(" more.");
        return new Text(n == 1 ? "Scheduled price took effect" : n + " scheduled prices took effect", sb.toString());
    }

    /** Sent to the person who ran an import that left rows out or failed. Nothing is sent when every row went through. */
    public static Text importFinished(String fileName, int created, int updated, int skipped, int failed) {
        String file = fileName == null || fileName.isBlank() ? "Your import" : "Your import of " + fileName.trim();
        return new Text("Catalogue import finished with problems",
                file + " finished: " + created + " added, " + updated + " updated, " + skipped + " left out, " + failed + " failed. Open Import & export to see the problems.");
    }

    public static boolean importNeedsAlert(int skipped, int failed) { return skipped > 0 || failed > 0; }

    /** The people to alert: the list without the person who did the action, and without repeats or blanks. */
    public static List<UUID> without(List<UUID> users, UUID actor) {
        List<UUID> out = new ArrayList<>();
        for (UUID u : users) if (u != null && !Objects.equals(u, actor) && !out.contains(u)) out.add(u);
        return out;
    }

    private static String name(String s) { return s == null || s.isBlank() ? "An item" : s.trim(); }
    private static String clean(String s) { return s == null ? "" : s.trim(); }
}
