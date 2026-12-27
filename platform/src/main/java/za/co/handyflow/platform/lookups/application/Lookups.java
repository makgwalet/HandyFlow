package za.co.handyflow.platform.lookups.application;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ListPage;
import za.co.handyflow.platform.shared.ListPages;
import za.co.handyflow.platform.shared.ListQuery;
import za.co.handyflow.platform.shared.ListRequest;
import za.co.handyflow.platform.shared.LookupProvider;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/** Finds the provider of a kind, asks for the right and the module, and reads the rows. */
@Service
public class Lookups {

    static final int USUAL = 20, MOST = 50;

    /** @param status the word the record itself uses, such as ACTIVE or TERMINATED */
    public record Item(UUID id, String label, String hint, String status) {}

    private final Map<String, LookupProvider> kinds = new TreeMap<>();
    private final ListPages pages;
    private final FeatureGuard featureGuard;

    public Lookups(List<LookupProvider> providers, ListPages pages, FeatureGuard featureGuard) {
        for (LookupProvider p : providers) if (kinds.put(p.kind(), p) != null) throw new IllegalStateException("Two lookups are called " + p.kind());
        this.pages = pages;
        this.featureGuard = featureGuard;
    }

    public Set<String> kinds() { return kinds.keySet(); }

    /**
     * @param q   words to look for among the records that can be chosen
     * @param ids the records a form already holds; then q is not used, and a record that can no longer be chosen comes too, with its status.
     *            One that does not exist, or that this person may not see, is left out.
     */
    @Transactional
    public ListPage<Item> find(String kind, TenantId tenant, Set<String> held, UUID user, String q, Integer size, List<UUID> ids) {
        LookupProvider p = kinds.get(kind);
        if (p == null) throw new HandyFlowException("There is no list called " + kind, HttpStatus.NOT_FOUND, "NOT_FOUND");
        if (p.module() != null) featureGuard.requireModule(p.module());
        if (!p.mayRead(tenant, held, user)) throw new AccessDeniedException("You may not see " + kind);
        boolean saved = ids != null && !ids.isEmpty();
        if (saved && ids.size() > ListRequest.MOST) throw new HandyFlowException("Ask for at most " + ListRequest.MOST + " at a time", HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED");

        LookupProvider.Lookup l = p.lookup(tenant, held, user);
        ListQuery records = saved ? l.records().in("r.id", ids) : l.records().and(l.open());
        int rows = saved ? ListRequest.MOST : size == null ? USUAL : Math.max(1, Math.min(size, MOST));
        return pages.rows(records, new ListRequest(saved ? null : q, null, rows, null, null), "r.id, " + l.label() + ", NULLIF(" + l.hint() + ", ''), " + l.status(),
                (rs, i) -> new Item(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4)));
    }
}
