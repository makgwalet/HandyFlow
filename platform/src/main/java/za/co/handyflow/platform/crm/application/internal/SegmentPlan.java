package za.co.handyflow.platform.crm.application.internal;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import za.co.handyflow.platform.crm.application.internal.SegmentRules.Condition;
import za.co.handyflow.platform.crm.domain.model.CustomerStatus;
import za.co.handyflow.platform.crm.domain.model.CustomerType;
import za.co.handyflow.platform.crm.domain.model.LeadSource;
import za.co.handyflow.platform.crm.domain.model.LeadStage;

/**
 * Which of a segment's conditions the database can answer. Pure. It only ever narrows: a condition is passed on only when the database's
 * answer is the same as, or wider than, {@link SegmentRules#matches}. Tags, deal value, custom fields and "has no email/phone" are left
 * to the rules (blank means different things to Java and to SQL, and the wider answer would be wrong for "has no").
 */
final class SegmentPlan {
    private SegmentPlan() {}

    /** One condition the database can answer. kind is one of: EQ, NE (also true when empty), NULL, NOT_NULL, SINCE, BEFORE, FILLED. */
    record Part(String attribute, String kind, Object value) {}

    /** The conditions the database can answer, in order. Anything it cannot answer exactly is left out. */
    static List<Part> plan(List<Condition> conditions, Instant now) {
        List<Part> out = new ArrayList<>();
        for (Condition c : conditions) {
            if (c == null || c.field() == null || c.op() == null) continue;
            String v = c.value() == null ? "" : c.value().strip();
            boolean is = "IS".equals(c.op());
            try {
                switch (c.field()) {
                    case "TYPE" -> out.add(new Part("customerType", is ? "EQ" : "NE", CustomerType.valueOf(v)));
                    case "STATUS" -> out.add(new Part("status", is ? "EQ" : "NE", CustomerStatus.valueOf(v)));
                    case "SOURCE" -> out.add(new Part("leadSource", is ? "EQ" : "NE", LeadSource.valueOf(v)));
                    case "STAGE" -> out.add(new Part("pipelineStage", is ? "EQ" : "NE", LeadStage.valueOf(v)));
                    case "OWNER" -> {
                        if (SegmentRules.UNASSIGNED.equals(v)) out.add(new Part("ownerId", is ? "NULL" : "NOT_NULL", null));
                        else out.add(new Part("ownerId", is ? "EQ" : "NE", UUID.fromString(v)));
                    }
                    case "CREATED", "UPDATED" -> {
                        Instant cut = now.minus(Duration.ofDays(Integer.parseInt(v)));
                        String attr = "CREATED".equals(c.field()) ? "createdAt" : "updatedAt";
                        if ("WITHIN_DAYS".equals(c.op())) out.add(new Part(attr, "SINCE", cut));
                        else if ("OLDER_THAN_DAYS".equals(c.op())) out.add(new Part(attr, "BEFORE", cut));
                    }
                    case "EMAIL" -> { if ("IS_SET".equals(c.op())) out.add(new Part("email", "FILLED", null)); }
                    case "PHONE" -> { if ("IS_SET".equals(c.op())) out.add(new Part("phone", "FILLED", null)); }
                    default -> { }
                }
            } catch (IllegalArgumentException e) {
                // a stored value that no longer reads (a removed option, a bad number): do not narrow on it
            }
        }
        return out;
    }
}
