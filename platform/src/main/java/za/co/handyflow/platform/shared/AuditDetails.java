package za.co.handyflow.platform.shared;

import java.math.BigDecimal;
import java.time.temporal.TemporalAccessor;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Builds the before/after maps written to the audit trail. The trail's maps may not hold nulls, so a pair with no value is left out. */
public final class AuditDetails {

    private AuditDetails() {}

    /** Pairs of name, value. Ids, dates and money are stored as text so the stored JSON reads the same everywhere; text, numbers and booleans as given. */
    public static Map<String, Object> of(Object... pairs) {
        if (pairs.length % 2 != 0) throw new IllegalArgumentException("details takes name and value pairs");
        Map<String, Object> out = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            Object v = pairs[i + 1];
            if (v == null) continue;
            out.put(String.valueOf(pairs[i]), v instanceof UUID || v instanceof TemporalAccessor || v instanceof BigDecimal ? v.toString() : v);
        }
        return out;
    }
}
