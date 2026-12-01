package za.co.handyflow.platform.complianceservices.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.complianceservices.domain.model.ClientTender;
import za.co.handyflow.platform.complianceservices.domain.model.ClientTenderPersonnel;
import za.co.handyflow.platform.complianceservices.domain.repository.ClientTenderPersonnelRepository;
import za.co.handyflow.platform.complianceservices.domain.repository.ClientTenderRepository;
import za.co.handyflow.platform.complianceservices.dto.AddClientTenderPersonnelRequest;
import za.co.handyflow.platform.complianceservices.dto.ClientTenderPersonnelResponse;
import za.co.handyflow.platform.hr.application.HrFacade;
import za.co.handyflow.platform.hr.EmployeeSummary;
import za.co.handyflow.platform.shared.AuditDetails;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/**
 * Client-scoped counterpart to compliancetender.TenderPersonnelService —
 * identical write/read asymmetry: strict at write time (the employee
 * must actually exist in this tenant's own HR before being referenced —
 * see ClientTenderPersonnel's own Javadoc for why it's THIS tenant's HR,
 * not the client's), tolerant at read time (a since-deleted employee
 * doesn't make an existing tender's personnel list unreadable, it just
 * reports employeeFound=false for that line).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ClientTenderPersonnelService {

    private final ClientTenderPersonnelRepository personnelRepository;
    private final ClientTenderRepository tenderRepository;
    private final HrFacade hrFacade;
    private final ClientTenderAuditLog audit;

    @Transactional
    public ClientTenderPersonnelResponse addPersonnel(TenantId tenantId, UUID clientTenderId,
                                                       AddClientTenderPersonnelRequest req, UUID createdBy) {
        requirePreparing(tenderRepository.findByIdForTenant(tenantId, clientTenderId)
                .orElseThrow(() -> new ResourceNotFoundException("ClientTender", clientTenderId.toString())));

        EmployeeSummary employee = hrFacade.findEmployeeById(tenantId, req.employeeId())
                .orElseThrow(() -> new HandyFlowException(
                        "No HR employee found with id " + req.employeeId() + " — add them in HR first",
                        HttpStatus.BAD_REQUEST, "EMPLOYEE_NOT_FOUND"));

        boolean duplicate = personnelRepository.findByTender(tenantId, clientTenderId).stream()
                .anyMatch(p -> p.getEmployeeId().equals(req.employeeId()) && p.getRole().equalsIgnoreCase(req.role().trim()));
        if (duplicate) throw new IllegalStateException(employee.fullName() + " is already on this tender as " + req.role().trim() + ".");

        ClientTenderPersonnel personnel = ClientTenderPersonnel.create(tenantId, clientTenderId, req.employeeId(),
                req.role(), createdBy);
        personnelRepository.save(personnel);
        audit.record(tenantId, "CLIENT_TENDER_PERSONNEL_ADDED", clientTenderId, null, AuditDetails.of("employeeId", req.employeeId(), "name", employee.fullName(), "role", req.role()));
        log.info("Client tender personnel added tender={} employee={} role={} tenant={}",
                clientTenderId, req.employeeId(), req.role(), tenantId);
        return toResponse(personnel, employee);
    }

    /** The people named in a tender are part of what was submitted, and are frozen into its snapshot; they change only while it is being prepared. */
    private static void requirePreparing(ClientTender tender) {
        if (!tender.isPreparing()) throw new IllegalStateException("Key personnel can only be changed while the tender is being prepared.");
    }

    @Transactional(readOnly = true)
    public List<ClientTenderPersonnelResponse> getPersonnel(TenantId tenantId, UUID clientTenderId) {
        tenderRepository.findByIdForTenant(tenantId, clientTenderId)
                .orElseThrow(() -> new ResourceNotFoundException("ClientTender", clientTenderId.toString()));

        return personnelRepository.findByTender(tenantId, clientTenderId).stream()
                .map(p -> toResponse(p, hrFacade.findEmployeeById(tenantId, p.getEmployeeId()).orElse(null)))
                .toList();
    }

    @Transactional
    public void removePersonnel(TenantId tenantId, UUID id) {
        ClientTenderPersonnel personnel = personnelRepository.findByIdForTenant(tenantId, id)
                .orElseThrow(() -> new ResourceNotFoundException("ClientTenderPersonnel", id.toString()));
        requirePreparing(tenderRepository.findByIdForTenant(tenantId, personnel.getClientTenderId())
                .orElseThrow(() -> new ResourceNotFoundException("ClientTender", personnel.getClientTenderId().toString())));
        personnelRepository.delete(personnel);
        audit.record(tenantId, "CLIENT_TENDER_PERSONNEL_REMOVED", personnel.getClientTenderId(), AuditDetails.of("employeeId", personnel.getEmployeeId(), "role", personnel.getRole()), null);
        log.info("Client tender personnel removed id={} tenant={}", id, tenantId);
    }

    private ClientTenderPersonnelResponse toResponse(ClientTenderPersonnel p, EmployeeSummary employee) {
        return new ClientTenderPersonnelResponse(p.getId(), p.getClientTenderId(), p.getEmployeeId(), p.getRole(),
                employee != null, employee != null ? employee.fullName() : null,
                employee != null ? employee.employeeNumber() : null, p.getCreatedAt());
    }
}
