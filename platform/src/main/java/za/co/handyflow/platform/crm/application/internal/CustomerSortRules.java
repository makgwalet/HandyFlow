package za.co.handyflow.platform.crm.application.internal;

import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/** Which orders the customer list may be sorted in. Pure. Anything else becomes name A-Z, so a bad {@code sort} parameter cannot fail the query. */
public final class CustomerSortRules {
    public static final List<String> ALLOWED = List.of("name", "createdAt", "updatedAt");

    private CustomerSortRules() {}

    /** The first allowed field asked for, with the asked direction, then name as the tie-break; name A-Z when none. */
    public static Pageable sanitise(Pageable p) {
        Sort.Order pick = null;
        for (Sort.Order o : p.getSort()) {
            if (ALLOWED.contains(o.getProperty())) { pick = o; break; }
        }
        Sort sort = pick == null ? Sort.by(Sort.Direction.ASC, "name")
                : pick.getProperty().equals("name") ? Sort.by(pick.getDirection(), "name")
                : Sort.by(pick.getDirection(), pick.getProperty()).and(Sort.by(Sort.Direction.ASC, "name"));
        return PageRequest.of(p.getPageNumber(), p.getPageSize(), sort);
    }
}
