package za.co.handyflow.platform.invoicing.domain.repository;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import za.co.handyflow.platform.invoicing.domain.model.QuoteLineItem;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/** Where a catalogue item is still on an open quote (a draft or sent one, not deleted). */
public interface QuoteItemUseRepository extends Repository<QuoteLineItem, UUID> {

    @Query("""
        SELECT DISTINCT q.quoteNumber FROM QuoteLineItem li JOIN li.quote q
        WHERE li.tenantId = :tenantId AND li.catalogueItemId = :itemId AND q.deletedAt IS NULL
          AND q.status IN (za.co.handyflow.platform.invoicing.domain.model.QuoteStatus.DRAFT,
                           za.co.handyflow.platform.invoicing.domain.model.QuoteStatus.SENT)
        ORDER BY q.quoteNumber
        """)
    List<String> openQuoteNumbers(TenantId tenantId, UUID itemId, Pageable limit);
}
