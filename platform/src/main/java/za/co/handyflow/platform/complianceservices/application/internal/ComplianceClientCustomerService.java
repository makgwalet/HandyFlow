package za.co.handyflow.platform.complianceservices.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.complianceservices.domain.model.ComplianceClient;
import za.co.handyflow.platform.complianceservices.domain.repository.ComplianceClientRepository;
import za.co.handyflow.platform.crm.CrmCustomerCreator;
import za.co.handyflow.platform.crm.CrmFacade;
import za.co.handyflow.platform.shared.ConflictException;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.UUID;

/**
 * A client can only be invoiced once it is linked to a customer in CRM. This links a client to an existing customer, or adds the
 * client to CRM as a new customer and links that. Nothing else about the client or the customer changes.
 */
@Service
@RequiredArgsConstructor
public class ComplianceClientCustomerService {

    private final ComplianceClientRepository clients;
    private final CrmFacade crm;
    private final CrmCustomerCreator creator;

    public record Linked(UUID customerId, String customerName) {}

    @Transactional
    public Linked createAndLink(TenantId tenantId, UUID clientId, UUID by) {
        ComplianceClient c = find(tenantId, clientId);
        requireUnlinked(c);
        UUID customerId;
        try {
            customerId = creator.createCustomer(tenantId, c.getName(), c.getContactEmail(), c.getContactPhone());
        } catch (ConflictException e) {
            throw new HandyFlowException(e.getMessage() + ". Link this client to that customer instead.", HttpStatus.CONFLICT, "CLIENT_CUSTOMER_EXISTS");
        }
        c.linkCrmCustomer(customerId, by);
        clients.save(c);
        return new Linked(customerId, c.getName());
    }

    @Transactional
    public Linked link(TenantId tenantId, UUID clientId, UUID customerId, UUID by) {
        if (customerId == null) throw new HandyFlowException("Choose a customer", HttpStatus.BAD_REQUEST, "CLIENT_CUSTOMER_REQUIRED");
        ComplianceClient c = find(tenantId, clientId);
        requireUnlinked(c);
        var found = crm.findCustomerById(tenantId, customerId)
                .orElseThrow(() -> new HandyFlowException("No customer found with that id", HttpStatus.NOT_FOUND, "CLIENT_CUSTOMER_NOT_FOUND"));
        clients.findByCrmCustomerId(tenantId, customerId).ifPresent(other -> {
            throw new HandyFlowException("That customer is already linked to \"" + other.getName() + "\"", HttpStatus.CONFLICT, "CRM_CUSTOMER_ALREADY_LINKED");
        });
        c.linkCrmCustomer(customerId, by);
        clients.save(c);
        return new Linked(customerId, found.name());
    }

    private static void requireUnlinked(ComplianceClient c) {
        if (c.getCrmCustomerId() != null) throw new HandyFlowException("This client is already linked to a customer", HttpStatus.CONFLICT, "CLIENT_ALREADY_LINKED");
    }

    private ComplianceClient find(TenantId tenantId, UUID id) {
        return clients.findByIdForTenant(tenantId, id).orElseThrow(() -> new ResourceNotFoundException("ComplianceClient", id.toString()));
    }
}
