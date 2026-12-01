package za.co.handyflow.platform.compliancetender.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.compliancetender.domain.model.Tender;
import za.co.handyflow.platform.compliancetender.domain.model.TenderPersonnel;
import za.co.handyflow.platform.compliancetender.domain.repository.TenderPersonnelRepository;
import za.co.handyflow.platform.compliancetender.domain.repository.TenderRepository;
import za.co.handyflow.platform.compliancetender.dto.AddTenderPersonnelRequest;
import za.co.handyflow.platform.compliancetender.dto.TenderPersonnelResponse;
import za.co.handyflow.platform.hr.application.HrFacade;
import za.co.handyflow.platform.hr.EmployeeSummary;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/**
 * The first real cross-module reference in this module — see
 * TenderPersonnel's own Javadoc for the reference-not-copy design.
 * addPersonnel validates the employee actually exists in HR before
 * storing the reference (fail at write time, not silently at read time),
 * but getPersonnel tolerates a since-deleted employee gracefully
 * (employeeFound=false) rather than throwing — a tender shouldn't become
 * unreadable because an old reference no longer resolves.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TenderPersonnelService {

    private final TenderPersonnelRepository personnelRepository;
    private final TenderRepository tenderRepository;
    private final HrFacade hrFacade;
    private final TenderAuditLog audit;

    @Transactional
    public TenderPersonnelResponse addPersonnel(TenantId tenantId, UUID tenderId,
                                                AddTenderPersonnelRequest req, UUID createdBy) {
        Tender tender = tenderRepository.findByIdForTenant(tenantId, tenderId)
                .orElseThrow(() -> new ResourceNotFoundException("Tender", tenderId.toString()));
        requirePreparing(tender);

        boolean hasEmployee = req.employeeId() != null;
        boolean hasExternal = req.externalName() != null && !req.externalName().isBlank();
        if (hasEmployee == hasExternal) {
            throw new HandyFlowException("Choose either an HR employee, or enter the name of someone outside HR.",
                    HttpStatus.BAD_REQUEST, "PERSONNEL_WHO");
        }

        if (hasExternal) {
            TenderPersonnel external = TenderPersonnel.createExternal(tenantId, tenderId, req.personType(), req.externalName(),
                    req.externalOrganisation(), req.role(), createdBy);
            boolean duplicate = personnelRepository.findByTender(tenantId, tenderId).stream().anyMatch(p -> p.isExternal()
                    && p.getExternalName().equalsIgnoreCase(external.getExternalName()) && p.getRole().equalsIgnoreCase(external.getRole()));
            if (duplicate) throw new IllegalStateException(external.getExternalName() + " is already on this tender as " + external.getRole() + ".");
            personnelRepository.save(external);
            audit.tender(tenantId, "TENDER_PERSONNEL_ADDED", tenderId, null, TenderAuditLog.details("name", external.getExternalName(), "role", external.getRole(), "type", external.getPersonType(), "external", true));
            log.info("Tender personnel (external {}) added tender={} role={} tenant={}", external.getPersonType(), tenderId, external.getRole(), tenantId);
            return toResponse(external, null);
        }

        EmployeeSummary employee = hrFacade.findEmployeeById(tenantId, req.employeeId())
                .orElseThrow(() -> new HandyFlowException(
                        "No HR employee found with id " + req.employeeId() + " — add them in HR first",
                        HttpStatus.BAD_REQUEST, "EMPLOYEE_NOT_FOUND"));

        TenderPersonnel personnel = TenderPersonnel.create(tenantId, tenderId, req.employeeId(), req.role(), createdBy);
        personnelRepository.save(personnel);
        audit.tender(tenantId, "TENDER_PERSONNEL_ADDED", tenderId, null, TenderAuditLog.details("employeeId", req.employeeId(), "name", employee.fullName(), "role", req.role(), "external", false));
        log.info("Tender personnel added tender={} employee={} role={} tenant={}",
                tenderId, req.employeeId(), req.role(), tenantId);
        return toResponse(personnel, employee);
    }

    @Transactional(readOnly = true)
    public List<TenderPersonnelResponse> getPersonnel(TenantId tenantId, UUID tenderId) {
        tenderRepository.findByIdForTenant(tenantId, tenderId)
                .orElseThrow(() -> new ResourceNotFoundException("Tender", tenderId.toString()));

        return personnelRepository.findByTender(tenantId, tenderId).stream()
                .map(p -> toResponse(p, p.isExternal() ? null : hrFacade.findEmployeeById(tenantId, p.getEmployeeId()).orElse(null)))
                .toList();
    }

    @Transactional
    public void removePersonnel(TenantId tenantId, UUID id) {
        TenderPersonnel personnel = personnelRepository.findByIdForTenant(tenantId, id)
                .orElseThrow(() -> new ResourceNotFoundException("TenderPersonnel", id.toString()));
        requirePreparing(tenderRepository.findByIdForTenant(tenantId, personnel.getTenderId())
                .orElseThrow(() -> new ResourceNotFoundException("Tender", personnel.getTenderId().toString())));
        personnelRepository.delete(personnel);
        audit.tender(tenantId, "TENDER_PERSONNEL_REMOVED", personnel.getTenderId(), TenderAuditLog.details("role", personnel.getRole(), "employeeId", personnel.getEmployeeId(), "name", personnel.getExternalName()), null);
        log.info("Tender personnel removed id={} tenant={}", id, tenantId);
    }

    /** Once submitted, the key personnel are the record of what was offered (and are frozen in the snapshot): they change only while the tender is being prepared. */
    private static void requirePreparing(Tender tender) {
        if (!tender.isPreparing()) {
            throw new IllegalStateException("Key personnel can only be changed while the tender is being prepared.");
        }
    }

    private TenderPersonnelResponse toResponse(TenderPersonnel p, EmployeeSummary employee) {
        if (p.isExternal()) {
            return new TenderPersonnelResponse(p.getId(), p.getTenderId(), null, p.getRole(), true, p.getExternalName(), null,
                    p.getCreatedAt(), p.getPersonType(), p.getExternalOrganisation());
        }
        return new TenderPersonnelResponse(p.getId(), p.getTenderId(), p.getEmployeeId(), p.getRole(),
                employee != null, employee != null ? employee.fullName() : null,
                employee != null ? employee.employeeNumber() : null, p.getCreatedAt(), p.getPersonType(), null);
    }
}
