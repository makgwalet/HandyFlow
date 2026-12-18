package za.co.handyflow.platform.tasks.domain.rules;

/** Saved board filters: a name and a small piece of text kept for the person who saved it. */
public final class TasksSavedFilterRules {

    public static final int MAX_NAME = 60;
    public static final int MAX_PER_BOARD = 20;
    public static final int MAX_FILTERS_LENGTH = 2000;

    private TasksSavedFilterRules() {}

    /** The name cleaned up: trimmed, spaces squeezed. Throws IllegalArgumentException with a readable message when it is empty or too long. */
    public static String cleanName(String raw) {
        String n = raw == null ? "" : raw.trim().replaceAll("\\s+", " ");
        if (n.isEmpty()) throw new IllegalArgumentException("Give this view a name");
        if (n.length() > MAX_NAME) throw new IllegalArgumentException("A name can be at most " + MAX_NAME + " characters");
        for (int i = 0; i < n.length(); i++) {
            if (Character.isISOControl(n.charAt(i))) throw new IllegalArgumentException("The name has characters that are not allowed");
        }
        return n;
    }

    /** The saved filters must be a JSON object of a sensible size. This is a light check; the page that reads it ignores anything it does not know. */
    public static String checkFilters(String raw) {
        String f = raw == null ? "" : raw.trim();
        if (f.length() < 2 || !f.startsWith("{") || !f.endsWith("}")) throw new IllegalArgumentException("The filters could not be saved");
        if (f.length() > MAX_FILTERS_LENGTH) throw new IllegalArgumentException("The filters are too long to save");
        return f;
    }
}
