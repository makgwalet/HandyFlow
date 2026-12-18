package za.co.handyflow.platform.tasks.domain.rules;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Tags on a task: short labels the company makes up. */
public final class TasksTagRules {

    public static final int MAX_TAGS = 10;
    public static final int MAX_LENGTH = 30;

    private TasksTagRules() {}

    /**
     * Cleans a list of tags: spaces trimmed and squeezed, blanks dropped, the same tag in any letter case kept once (the first spelling wins),
     * order kept. Throws IllegalArgumentException with a message the person can read when a tag is too long, has odd characters, or there
     * are too many. Null means "no tags".
     */
    public static List<String> normalise(List<String> raw) {
        List<String> out = new ArrayList<>();
        if (raw == null) return out;
        for (String r : raw) {
            if (r == null) continue;
            String t = r.trim().replaceAll("\\s+", " ");
            if (t.isEmpty()) continue;
            if (t.length() > MAX_LENGTH) throw new IllegalArgumentException("A tag can be at most " + MAX_LENGTH + " characters");
            for (int i = 0; i < t.length(); i++) {
                if (Character.isISOControl(t.charAt(i))) throw new IllegalArgumentException("Tags can only contain letters, numbers and punctuation");
            }
            String key = t.toLowerCase(Locale.ROOT);
            boolean seen = false;
            for (String o : out) if (o.toLowerCase(Locale.ROOT).equals(key)) { seen = true; break; }
            if (!seen) out.add(t);
        }
        if (out.size() > MAX_TAGS) throw new IllegalArgumentException("A task can have at most " + MAX_TAGS + " tags");
        return out;
    }
}
