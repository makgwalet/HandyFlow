package za.co.handyflow.platform.internalaudit.application.internal;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Compares two snapshots of a plan (V1131). Pure logic. A snapshot is a list of entries, each a map with entryId, area, quarter, status and
 * rationale. The result is one plain line per difference: an area added, an area no longer in the plan, or fields that changed.
 */
public final class PlanVersionRules {
    private PlanVersionRules() {}

    private static final List<String> FIELDS = List.of("quarter", "status", "rationale");

    public static List<String> compare(List<Map<String, Object>> before, List<Map<String, Object>> after) {
        Map<Object, Map<String, Object>> was = index(before), now = index(after);
        List<String> out = new ArrayList<>();
        for (var e : now.entrySet()) {
            Map<String, Object> n = e.getValue(), w = was.get(e.getKey());
            String area = String.valueOf(n.get("area"));
            if (w == null) { out.add(area + ": added" + (n.get("quarter") == null ? "" : " for quarter " + n.get("quarter"))); continue; }
            String s = PlanChangeRules.summary(w, n, FIELDS);
            if (!s.isEmpty()) out.add(area + ": " + s);
        }
        for (var e : was.entrySet()) if (!now.containsKey(e.getKey())) out.add(String.valueOf(e.getValue().get("area")) + ": no longer in the plan");
        return out;
    }

    private static Map<Object, Map<String, Object>> index(List<Map<String, Object>> list) {
        Map<Object, Map<String, Object>> m = new LinkedHashMap<>();
        if (list != null) for (Map<String, Object> e : list) m.put(Objects.requireNonNull(e.get("entryId")), e);
        return m;
    }
}
