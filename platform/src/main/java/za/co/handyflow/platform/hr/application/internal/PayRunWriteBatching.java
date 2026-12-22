package za.co.handyflow.platform.hr.application.internal;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.Session;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.hr.domain.model.PayRunBatchRules;

/**
 * Groups the database writes of one pay run calculation (HR audit 3.9), for this calculation only: it sets the batch size on the current session and
 * nothing else in the platform changes. Off unless {@code handyflow.hr.payrun-batch-size} is set to 2 or more. If it cannot be applied the run goes ahead
 * unbatched, which is the same result, only slower. Time a large run before keeping it on.
 */
@Component
@Slf4j
public class PayRunWriteBatching {

    @PersistenceContext
    private EntityManager entityManager;

    private final int size;

    public PayRunWriteBatching(@Value("${handyflow.hr.payrun-batch-size:0}") int configured) {
        this.size = PayRunBatchRules.effective(configured);
    }

    /** Call inside the pay run's transaction, before the payslips are written. Returns the size applied, 0 when off. */
    public int apply() {
        if (size == 0) return 0;
        try {
            entityManager.unwrap(Session.class).setJdbcBatchSize(size);
            return size;
        } catch (RuntimeException e) {
            log.warn("Pay run batching could not be applied ({}); the run is saved one row at a time.", e.getClass().getSimpleName());
            return 0;
        }
    }
}
