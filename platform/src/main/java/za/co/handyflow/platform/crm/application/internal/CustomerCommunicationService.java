package za.co.handyflow.platform.crm.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.crm.domain.model.CustomerCommunication;
import za.co.handyflow.platform.crm.domain.repository.CustomerCommunicationRepository;
import za.co.handyflow.platform.crm.domain.repository.CustomerRepository;
import za.co.handyflow.platform.crm.dto.CommunicationResponse;
import za.co.handyflow.platform.crm.dto.LogCommunicationRequest;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class CustomerCommunicationService {

    private final CustomerCommunicationRepository communicationRepository;
    private final CustomerRepository              customerRepository;

    @Transactional
    public CommunicationResponse log(TenantId tenantId, UUID customerId,
                                     LogCommunicationRequest req, UUID loggedBy) {
        if (!customerRepository.existsActiveById(tenantId, customerId)) {
            throw new ResourceNotFoundException("Customer", customerId.toString());
        }
        var communication = CustomerCommunication.create(
                tenantId, customerId, req.type(), req.direction(), req.summary(), req.occurredAt(), loggedBy);
        communicationRepository.save(communication);
        log.info("[CRM] Communication logged customer={} type={} direction={} tenant={}",
                customerId, req.type(), req.direction(), tenantId);
        return toResponse(communication);
    }

    @Transactional(readOnly = true)
    public List<CommunicationResponse> getForCustomer(TenantId tenantId, UUID customerId) {
        return communicationRepository.findByCustomer(tenantId, customerId).stream()
                .map(this::toResponse)
                .toList();
    }

    /** Optional, so the constructor and tests are unchanged. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private CrmAuditService audit;

    /** Deletes a logged communication that belongs to this customer, and records who removed what on the audit trail. */
    @Transactional
    public void delete(TenantId tenantId, UUID customerId, UUID communicationId) {
        var communication = communicationRepository.findByIdAndTenant(tenantId, communicationId)
                .filter(c -> customerId == null || customerId.equals(c.getCustomerId()))
                .orElseThrow(() -> new ResourceNotFoundException("Communication", communicationId.toString()));
        communicationRepository.delete(communication);
        if (audit != null) {
            String name = customerRepository.findActiveById(tenantId, communication.getCustomerId()).map(c -> c.getName()).orElse("Customer");
            audit.record(tenantId, za.co.handyflow.platform.crm.domain.model.AuditEntity.CUSTOMER, communication.getCustomerId(), name,
                    za.co.handyflow.platform.crm.domain.model.AuditAction.DELETED,
                    "Deleted a logged " + communication.getType().name().toLowerCase() + " (" + communication.getDirection().name().toLowerCase()
                            + ", " + communication.getOccurredAt() + ")");
        }
    }

    private CommunicationResponse toResponse(CustomerCommunication c) {
        return new CommunicationResponse(
                c.getId(), c.getCustomerId(), c.getType().name(), c.getDirection().name(),
                c.getSummary(), c.getOccurredAt(), c.getLoggedBy(), c.getCreatedAt()
        );
    }
}