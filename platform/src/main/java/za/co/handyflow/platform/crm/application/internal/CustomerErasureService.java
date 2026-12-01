package za.co.handyflow.platform.crm.application.internal;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.crm.domain.model.AuditAction;
import za.co.handyflow.platform.crm.domain.model.AuditEntity;
import za.co.handyflow.platform.crm.domain.repository.CustomerRepository;
import za.co.handyflow.platform.shared.ConflictException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

/**
 * POPIA right to erasure. Wipes the personal details from a customer and from what hangs off it, but keeps the rows,
 * so invoices, bookings and the books still point at a record. It cannot be undone and the customer cannot be restored.
 * Consent records are kept: they are the proof of what was agreed and withdrawn.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CustomerErasureService {
    private final CustomerRepository customerRepository;
    private final CrmAuditService audit;
    @PersistenceContext
    private EntityManager em;

    @Transactional
    public void erase(TenantId tenantId, UUID customerId, String confirmName, UUID by) {
        var customer = customerRepository.findActiveById(tenantId, customerId)
                .orElseThrow(() -> new ResourceNotFoundException("Customer", customerId.toString()));
        if (!ErasureRules.confirms(customer.getName(), confirmName)) {
            throw new IllegalArgumentException("Type the customer's name exactly to confirm the erasure.");
        }
        String blocker = ErasureRules.blocker(customer.getName(),
                customerRepository.countActiveBookings(tenantId, customerId),
                customerRepository.countActiveBranches(tenantId, customerId),
                customerRepository.countUnpaidInvoices(tenantId, customerId));
        if (blocker != null) throw new ConflictException(blocker);

        Instant now = Instant.now();
        // The timeline and audit log hold names, e-mail addresses and diffs of them.
        em.createQuery("UPDATE CustomerActivity a SET a.payload = null, a.note = null WHERE a.tenantId = :t AND a.customer.id = :id")
                .setParameter("t", tenantId).setParameter("id", customerId).executeUpdate();
        em.createQuery("UPDATE CrmAuditEvent e SET e.entityName = :n, e.detail = null WHERE e.tenantId = :t AND e.entityId = :id")
                .setParameter("n", ErasureRules.ERASED_NAME).setParameter("t", tenantId).setParameter("id", customerId).executeUpdate();
        em.createQuery("UPDATE Contact c SET c.firstName = :f, c.lastName = :l, c.email = null, c.phone = null, c.jobTitle = null, c.notes = null, c.deletedAt = :now "
                        + "WHERE c.tenantId = :t AND c.customer.id = :id")
                .setParameter("f", ErasureRules.ERASED_CONTACT_FIRST).setParameter("l", ErasureRules.ERASED_CONTACT_LAST)
                .setParameter("now", now).setParameter("t", tenantId).setParameter("id", customerId).executeUpdate();
        em.createQuery("DELETE FROM CustomerCommunication c WHERE c.tenantId = :t AND c.customerId = :id")
                .setParameter("t", tenantId).setParameter("id", customerId).executeUpdate();
        em.createQuery("UPDATE CustomerFollowUp f SET f.note = :n WHERE f.tenantId = :t AND f.customerId = :id")
                .setParameter("n", ErasureRules.ERASED_NOTE).setParameter("t", tenantId).setParameter("id", customerId).executeUpdate();
        em.createQuery("UPDATE Opportunity o SET o.name = :n, o.notes = null, o.lostNote = null WHERE o.tenantId = :t AND o.customerId = :id")
                .setParameter("n", ErasureRules.ERASED_DEAL).setParameter("t", tenantId).setParameter("id", customerId).executeUpdate();
        em.flush();
        em.clear();   // the bulk updates bypassed the persistence context

        var fresh = customerRepository.findActiveById(tenantId, customerId).orElseThrow();
        fresh.anonymise(by);
        customerRepository.save(fresh);
        audit.record(tenantId, AuditEntity.CUSTOMER, customerId, ErasureRules.ERASED_NAME, AuditAction.DELETED, "Erased under POPIA");
        log.info("[CRM][POPIA] Customer erased id={} tenant={} by={}", customerId, tenantId, by);
    }
}
