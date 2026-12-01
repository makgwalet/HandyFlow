package za.co.handyflow.platform.crm.application.internal;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;
import za.co.handyflow.platform.crm.dto.BulkCustomerRequest.Action;

/** What a bulk change must satisfy before anything is touched. Pure. */
public final class BulkRules {
    public static final int MAX = 200;

    private BulkRules() {}

    /** The ids without repeats or blanks, in the order given. Throws a plain message when the request cannot be run. */
    public static List<UUID> check(Action action, List<UUID> ids, String tag) {
        return check(action, ids, tag, null);
    }

    public static List<UUID> check(Action action, List<UUID> ids, String tag, za.co.handyflow.platform.crm.domain.model.CustomerStatus status) {
        return check(action, ids, tag, status, null, null);
    }

    /** Just the ids, for actions that need nothing else (delete). */
    public static List<UUID> checkIds(List<UUID> ids) {
        if (ids == null) throw new IllegalArgumentException("Choose at least one customer");
        LinkedHashSet<UUID> clean = new LinkedHashSet<>();
        for (UUID id : ids) if (id != null) clean.add(id);
        if (clean.isEmpty()) throw new IllegalArgumentException("Choose at least one customer");
        if (clean.size() > MAX) throw new IllegalArgumentException("Change at most " + MAX + " customers at a time");
        return List.copyOf(clean);
    }

    /** {@code stage} and {@code lostReason} matter for SET_STAGE: a lost lead needs a reason. */
    public static List<UUID> check(Action action, List<UUID> ids, String tag, za.co.handyflow.platform.crm.domain.model.CustomerStatus status,
                                   za.co.handyflow.platform.crm.domain.model.LeadStage stage, za.co.handyflow.platform.crm.domain.model.LostReason lostReason) {
        if (action == null) throw new IllegalArgumentException("Choose what to do");
        if (ids == null) throw new IllegalArgumentException("Choose at least one customer");
        LinkedHashSet<UUID> clean = new LinkedHashSet<>();
        for (UUID id : ids) if (id != null) clean.add(id);
        if (clean.isEmpty()) throw new IllegalArgumentException("Choose at least one customer");
        if (clean.size() > MAX) throw new IllegalArgumentException("Change at most " + MAX + " customers at a time");
        if ((action == Action.ADD_TAG || action == Action.REMOVE_TAG) && (tag == null || tag.isBlank())) {
            throw new IllegalArgumentException("Choose a tag");
        }
        if (action == Action.ADD_TAG) TagRules.clean(tag);
        if (action == Action.SET_STATUS && status == null) throw new IllegalArgumentException("Choose a status");
        if (action == Action.SET_STAGE) {
            if (stage == null) throw new IllegalArgumentException("Choose a stage");
            if (stage == za.co.handyflow.platform.crm.domain.model.LeadStage.LOST && lostReason == null) throw new IllegalArgumentException("Say why they were lost");
        }
        return List.copyOf(clean);
    }
}
