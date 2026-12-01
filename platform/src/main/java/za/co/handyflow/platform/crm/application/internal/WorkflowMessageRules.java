package za.co.handyflow.platform.crm.application.internal;

import java.math.BigDecimal;
import java.util.Locale;
import za.co.handyflow.platform.crm.domain.model.LeadStage;

/** The words of a workflow's "tell the owner" message. Pure. */
final class WorkflowMessageRules {
    private WorkflowMessageRules() {}

    static String title(String leadName) {
        String n = leadName == null || leadName.isBlank() ? "a lead" : leadName.strip();
        return "Update on " + n;
    }

    /** The rule's own text, then one line with where the lead stands (stage and deal value, whichever are known). */
    static String message(String text, LeadStage stage, BigDecimal dealValue) {
        StringBuilder sb = new StringBuilder(text == null ? "" : text.strip());
        StringBuilder ctx = new StringBuilder();
        if (stage != null) ctx.append("Stage: ").append(stage.name().charAt(0)).append(stage.name().substring(1).toLowerCase(Locale.ROOT));
        if (dealValue != null && dealValue.signum() > 0) {
            if (ctx.length() > 0) ctx.append(" · ");
            ctx.append("Deal value: ").append(ReportDigest.money(dealValue));
        }
        if (ctx.length() > 0) sb.append(sb.length() > 0 ? "\n" : "").append(ctx);
        return sb.toString();
    }
}
