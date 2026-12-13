package za.co.handyflow.platform.contracting.domain.model;

import java.util.UUID;

/**
 * The person who wrote a template's wording should not be the one who records its legal review. In an organisation where nobody
 * else could, they may (the review itself still names the attorney who did the work).
 */
public final class TemplateReviewRules {
    private TemplateReviewRules() {}

    public static boolean mayRecord(UUID lastEditor, UUID recorder, long othersWhoCouldRecord) {
        if (lastEditor == null || recorder == null || !lastEditor.equals(recorder)) return true;
        return othersWhoCouldRecord == 0;
    }

    public static String refusal(long others) {
        return "You wrote this wording, so someone else should record its legal review (" + others + " other "
                + (others == 1 ? "person" : "people") + " can). Ask them to do it.";
    }
}
