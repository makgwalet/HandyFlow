package za.co.handyflow.platform.invoicing.domain.repository;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import za.co.handyflow.platform.invoicing.domain.model.RecurringLineItem;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/** Where a catalogue item is still on a recurring schedule that is running or paused. */
public interface ScheduleItemUseRepository extends Repository<RecurringLineItem, UUID> {

    @Query("""
        SELECT DISTINCT s.title FROM RecurringLineItem li JOIN li.schedule s
        WHERE li.tenantId = :tenantId AND li.catalogueItemId = :itemId
          AND s.status IN (za.co.handyflow.platform.invoicing.domain.model.RecurringScheduleStatus.ACTIVE,
                           za.co.handyflow.platform.invoicing.domain.model.RecurringScheduleStatus.PAUSED)
        ORDER BY s.title
        """)
    List<String> runningScheduleTitles(TenantId tenantId, UUID itemId, Pageable limit);
}
