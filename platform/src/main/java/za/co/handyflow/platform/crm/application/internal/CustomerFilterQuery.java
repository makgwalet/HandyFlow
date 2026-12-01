package za.co.handyflow.platform.crm.application.internal;

import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import za.co.handyflow.platform.crm.domain.model.Customer;
import za.co.handyflow.platform.crm.domain.model.CustomerStatus;
import za.co.handyflow.platform.crm.domain.model.CustomerType;
import za.co.handyflow.platform.crm.domain.model.LeadSource;
import za.co.handyflow.platform.crm.domain.repository.CustomerRepository;
import za.co.handyflow.platform.shared.TenantId;

/**
 * Runs a {@link CustomerFilter} (and a search) against the repository. One place, used by the list and the export, so they cannot
 * disagree about what a filter means. Every parameter is non-null: an "any" flag plus a stand-in value.
 */
public final class CustomerFilterQuery {
    private CustomerFilterQuery() {}

    /** One page. {@code owner} overrides the filter's own owner (the "mine" case). */
    public static Page<Customer> page(CustomerRepository repo, TenantId tenantId, CustomerFilter f, String search, UUID owner, Pageable pageable) {
        UUID who = owner != null ? owner : f.ownerId();
        String term = CustomerFilter.containsPattern(search);
        String tag = f.cleanTag();
        return repo.findFiltered(tenantId,
                f.type() == null, f.type() == null ? CustomerType.CUSTOMER : f.type(),
                f.status() == null, f.status() == null ? CustomerStatus.ACTIVE : f.status(),
                who == null, who == null ? CustomerFilter.NO_OWNER : who,
                f.unowned(),
                f.source() == null, f.source() == null ? LeadSource.values()[0] : f.source(),
                tag.isEmpty(), tag,
                term.isEmpty(), term.isEmpty() ? "%" : term,
                pageable);
    }
}
