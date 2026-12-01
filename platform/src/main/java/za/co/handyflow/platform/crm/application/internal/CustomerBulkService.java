package za.co.handyflow.platform.crm.application.internal;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.crm.dto.BulkCustomerRequest;
import za.co.handyflow.platform.crm.dto.BulkCustomerResponse;
import za.co.handyflow.platform.shared.TenantId;

/**
 * Applies one change to many customers. Deliberately not transactional itself: each customer goes through the single-customer
 * method (its own transaction, its own checks, its own audit and timeline entry), so one that cannot be changed is reported
 * and the rest still go ahead.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class CustomerBulkService {
    private final CustomerService customerService;

    public BulkCustomerResponse run(TenantId tenantId, BulkCustomerRequest req) {
        List<UUID> ids = BulkRules.check(req.action(), req.ids(), req.tag(), req.status(), req.stage(), req.lostReason());
        List<BulkCustomerResponse.Failure> failures = new ArrayList<>();
        int done = 0;
        for (UUID id : ids) {
            try {
                switch (req.action()) {
                    case ADD_TAG -> customerService.addTag(tenantId, id, req.tag());
                    case REMOVE_TAG -> customerService.removeTag(tenantId, id, req.tag());
                    case ASSIGN_OWNER -> customerService.assignOwner(tenantId, id, req.ownerId());
                    case SET_STATUS -> customerService.changeStatus(tenantId, id, req.status());
                    case SET_STAGE -> customerService.changeStage(tenantId, id, req.stage(), req.lostReason(), req.lostNote());
                }
                done++;
            } catch (Exception e) {
                failures.add(new BulkCustomerResponse.Failure(id, e.getMessage() == null ? "Could not be changed" : e.getMessage()));
            }
        }
        log.info("[CRM] Bulk {} on {} customers: {} done, {} failed tenant={}", req.action(), ids.size(), done, failures.size(), tenantId);
        return new BulkCustomerResponse(done, failures.size(), failures);
    }

    /**
     * Soft-deletes customers (they can be restored). Each goes through the single-customer delete, so its guards apply: active
     * bookings, branches under it, unpaid invoices. The ones that are refused are listed with the reason.
     */
    public BulkCustomerResponse delete(TenantId tenantId, List<UUID> requested) {
        List<UUID> ids = BulkRules.checkIds(requested);
        List<BulkCustomerResponse.Failure> failures = new ArrayList<>();
        int done = 0;
        for (UUID id : ids) {
            try {
                customerService.softDeleteCustomer(tenantId, id);
                done++;
            } catch (Exception e) {
                failures.add(new BulkCustomerResponse.Failure(id, e.getMessage() == null ? "Could not be deleted" : e.getMessage()));
            }
        }
        log.info("[CRM] Bulk delete of {} customers: {} done, {} refused tenant={}", ids.size(), done, failures.size(), tenantId);
        return new BulkCustomerResponse(done, failures.size(), failures);
    }
}
