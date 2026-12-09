package za.co.handyflow.platform.bookkeeping.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToIntFunction;

/**
 * Pure rules for deciding which statement lines are new (Bookkeeping audit B1). No framework.
 * <p>
 * Lines are counted, not just compared: if the books already hold 1 line of "R5,000 on 3 March, Rent, money out"
 * and the file holds 2, one is new. Importing the same file twice therefore adds nothing, while two real payments
 * with the same text on the same day both come in.
 */
public final class BkImportRules {

    private BkImportRules() {}

    public record Key(LocalDate date, BigDecimal amount, String type, String description) {
        public Key {
            amount = amount.setScale(2, RoundingMode.HALF_UP);
            description = description == null ? "" : description.trim();
        }
    }

    /** keep[i] is true when line i of the file is new. {@code existing} gives how many matching lines the books already hold. */
    public static boolean[] keep(List<Key> fileKeys, ToIntFunction<Key> existing) {
        boolean[] keep = new boolean[fileKeys.size()];
        Map<Key, Integer> seen = new HashMap<>();
        Map<Key, Integer> held = new HashMap<>();
        for (int i = 0; i < fileKeys.size(); i++) {
            Key k = fileKeys.get(i);
            int already = held.computeIfAbsent(k, existing::applyAsInt);
            int n = seen.merge(k, 1, Integer::sum);
            keep[i] = n > already;
        }
        return keep;
    }
}
