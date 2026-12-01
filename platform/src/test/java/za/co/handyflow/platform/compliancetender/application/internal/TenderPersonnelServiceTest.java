package za.co.handyflow.platform.compliancetender.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import org.mockito.junit.jupiter.MockitoExtension;
import za.co.handyflow.platform.compliancetender.domain.model.Tender;
import za.co.handyflow.platform.compliancetender.domain.model.TenderPersonnel;
import za.co.handyflow.platform.compliancetender.domain.repository.TenderPersonnelRepository;
import za.co.handyflow.platform.compliancetender.domain.repository.TenderRepository;
import za.co.handyflow.platform.compliancetender.dto.AddTenderPersonnelRequest;
import za.co.handyflow.platform.hr.application.HrFacade;
import za.co.handyflow.platform.hr.EmployeeSummary;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/**
 * Regression test for TenderPersonnelService — the first real
 * cross-module reference in compliancetender. Confirms both halves of
 * the reference-not-copy design: a write-time check that the reference
 * actually resolves (can't add a non-existent employee), and a
 * read-time tolerance for a reference that no longer resolves (the
 * employee was since removed from HR) — a tender shouldn't become
 * unreadable because of that.
 */
@ExtendWith(MockitoExtension.class)
class TenderPersonnelServiceTest {

    @Mock private AuditTrailFacade trail;
    @Mock private TenderPersonnelRepository personnelRepository;
    @Mock private TenderRepository tenderRepository;
    @Mock private HrFacade hrFacade;

    private TenderPersonnelService service() {
        return new TenderPersonnelService(personnelRepository, tenderRepository, hrFacade, new TenderAuditLog(trail));
    }

    private static final TenantId TENANT = TenantId.generate();
    private static final UUID USER = UUID.randomUUID();

    private static EmployeeSummary employee(UUID id, String fullName, String employeeNumber) {
        return new EmployeeSummary(id, employeeNumber, "Jane", "Doe", fullName, "jane@example.com", null, "Project Manager", null, "ACTIVE");
    }

    private Tender sampleTender() {
        return Tender.create(TENANT, "TND-00001", "Test Tender", null, null, null, null, null, null, null, null, USER);
    }

    @Test
    @DisplayName("addPersonnel rejects an employeeId that doesn't exist in HR")
    void addPersonnel_unknownEmployee_throws() {
        UUID tenderId = UUID.randomUUID();
        UUID employeeId = UUID.randomUUID();
        when(tenderRepository.findByIdForTenant(TENANT, tenderId)).thenReturn(Optional.of(sampleTender()));
        when(hrFacade.findEmployeeById(TENANT, employeeId)).thenReturn(Optional.empty());

        var req = new AddTenderPersonnelRequest(employeeId, "Project Manager", null, null, null);

        assertThatThrownBy(() -> service().addPersonnel(TENANT, tenderId, req, USER))
                .isInstanceOf(HandyFlowException.class);
    }

    @Test
    @DisplayName("addPersonnel rejects a tender that doesn't belong to this tenant")
    void addPersonnel_unknownTender_throws() {
        UUID tenderId = UUID.randomUUID();
        when(tenderRepository.findByIdForTenant(TENANT, tenderId)).thenReturn(Optional.empty());

        var req = new AddTenderPersonnelRequest(UUID.randomUUID(), "Project Manager", null, null, null);

        assertThatThrownBy(() -> service().addPersonnel(TENANT, tenderId, req, USER))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("addPersonnel succeeds and returns the employee's current HR details, not a copy")
    void addPersonnel_validEmployee_returnsEnrichedResponse() {
        UUID tenderId = UUID.randomUUID();
        UUID employeeId = UUID.randomUUID();
        when(tenderRepository.findByIdForTenant(TENANT, tenderId)).thenReturn(Optional.of(sampleTender()));
        when(hrFacade.findEmployeeById(TENANT, employeeId))
                .thenReturn(Optional.of(employee(employeeId, "Thabo Mokoena", "EMP-0042")));

        var req = new AddTenderPersonnelRequest(employeeId, "Project Manager", null, null, null);
        var response = service().addPersonnel(TENANT, tenderId, req, USER);

        assertThat(response.employeeFound()).isTrue();
        assertThat(response.employeeFullName()).isEqualTo("Thabo Mokoena");
        assertThat(response.employeeNumber()).isEqualTo("EMP-0042");
        assertThat(response.role()).isEqualTo("Project Manager");
    }

    @Test
    @DisplayName("getPersonnel returns employeeFound=false, not an exception, for a since-deleted employee")
    void getPersonnel_deletedEmployee_returnsNotFoundFlagRatherThanThrowing() {
        UUID tenderId = UUID.randomUUID();
        UUID employeeId = UUID.randomUUID();
        TenderPersonnel personnel = TenderPersonnel.create(TENANT, tenderId, employeeId, "Site Agent", USER);

        when(tenderRepository.findByIdForTenant(TENANT, tenderId)).thenReturn(Optional.of(sampleTender()));
        when(personnelRepository.findByTender(TENANT, tenderId)).thenReturn(List.of(personnel));
        when(hrFacade.findEmployeeById(TENANT, employeeId)).thenReturn(Optional.empty()); // employee since removed

        var results = service().getPersonnel(TENANT, tenderId);

        assertThat(results).hasSize(1);
        assertThat(results.get(0).employeeFound()).isFalse();
        assertThat(results.get(0).employeeFullName()).isNull();
        assertThat(results.get(0).role()).isEqualTo("Site Agent"); // the role itself is still ours, unaffected
    }

    @Test
    @DisplayName("addPersonnel records a director, subcontractor or consultant who is not in HR, without touching HR")
    void addPersonnel_external() {
        UUID tenderId = UUID.randomUUID();
        when(tenderRepository.findByIdForTenant(TENANT, tenderId)).thenReturn(Optional.of(sampleTender()));
        when(personnelRepository.findByTender(TENANT, tenderId)).thenReturn(java.util.List.of());

        var req = new AddTenderPersonnelRequest(null, "Geotechnical engineer", "consultant", " Dr A Naidoo ", "Naidoo Geotech (Pty) Ltd");
        var response = service().addPersonnel(TENANT, tenderId, req, USER);

        assertThat(response.employeeId()).isNull();
        assertThat(response.employeeFound()).isTrue();
        assertThat(response.employeeFullName()).isEqualTo("Dr A Naidoo");
        assertThat(response.personType()).isEqualTo("CONSULTANT");
        assertThat(response.externalOrganisation()).isEqualTo("Naidoo Geotech (Pty) Ltd");
        org.mockito.Mockito.verifyNoInteractions(hrFacade);
    }

    @Test
    @DisplayName("addPersonnel needs exactly one of an HR employee or an outside name, and refuses the same outside person twice in a role")
    void addPersonnel_externalRules() {
        UUID tenderId = UUID.randomUUID();
        when(tenderRepository.findByIdForTenant(TENANT, tenderId)).thenReturn(Optional.of(sampleTender()));

        var neither = new AddTenderPersonnelRequest(null, "Foreman", null, " ", null);
        var both = new AddTenderPersonnelRequest(UUID.randomUUID(), "Foreman", "DIRECTOR", "Someone", null);
        var badType = new AddTenderPersonnelRequest(null, "Foreman", "WIZARD", "Someone", null);
        assertThatThrownBy(() -> service().addPersonnel(TENANT, tenderId, neither, USER)).isInstanceOf(HandyFlowException.class);
        assertThatThrownBy(() -> service().addPersonnel(TENANT, tenderId, both, USER)).isInstanceOf(HandyFlowException.class);
        assertThatThrownBy(() -> service().addPersonnel(TENANT, tenderId, badType, USER)).isInstanceOf(IllegalArgumentException.class);

        TenderPersonnel existing = TenderPersonnel.createExternal(TENANT, tenderId, "DIRECTOR", "Sam Dube", null, "Contracts director", USER);
        when(personnelRepository.findByTender(TENANT, tenderId)).thenReturn(java.util.List.of(existing));
        var dup = new AddTenderPersonnelRequest(null, "contracts director", "DIRECTOR", "SAM DUBE", null);
        assertThatThrownBy(() -> service().addPersonnel(TENANT, tenderId, dup, USER)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("getPersonnel lists an outside person by their own name and never asks HR for them")
    void getPersonnel_external() {
        UUID tenderId = UUID.randomUUID();
        when(tenderRepository.findByIdForTenant(TENANT, tenderId)).thenReturn(Optional.of(sampleTender()));
        when(personnelRepository.findByTender(TENANT, tenderId)).thenReturn(java.util.List.of(
                TenderPersonnel.createExternal(TENANT, tenderId, "SUBCONTRACTOR", "Kgosi Paving", null, "Paving", USER)));

        var out = service().getPersonnel(TENANT, tenderId);

        assertThat(out).hasSize(1);
        assertThat(out.get(0).employeeFullName()).isEqualTo("Kgosi Paving");
        assertThat(out.get(0).personType()).isEqualTo("SUBCONTRACTOR");
        org.mockito.Mockito.verifyNoInteractions(hrFacade);
    }

    private Tender submittedTender() {
        Tender tender = sampleTender();
        tender.transitionTo("IN_PREPARATION", USER);
        tender.transitionTo("INTERNAL_REVIEW", USER);
        tender.transitionTo("READY_TO_SUBMIT", USER);
        tender.transitionTo("SUBMITTED", USER);
        return tender;
    }

    @Test
    @DisplayName("key personnel cannot be added once the tender has been submitted")
    void addPersonnel_afterSubmission_refused() {
        UUID tenderId = UUID.randomUUID();
        when(tenderRepository.findByIdForTenant(TENANT, tenderId)).thenReturn(Optional.of(submittedTender()));

        assertThatThrownBy(() -> service().addPersonnel(TENANT, tenderId, new AddTenderPersonnelRequest(UUID.randomUUID(), "Site Manager", null, null, null), USER))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("being prepared");
    }

    @Test
    @DisplayName("key personnel cannot be removed once the tender has been submitted, and nothing is deleted")
    void removePersonnel_afterSubmission_refused() {
        UUID tenderId = UUID.randomUUID();
        var person = TenderPersonnel.create(TENANT, tenderId, UUID.randomUUID(), "Site Manager", USER);
        when(personnelRepository.findByIdForTenant(TENANT, person.getId())).thenReturn(Optional.of(person));
        when(tenderRepository.findByIdForTenant(TENANT, tenderId)).thenReturn(Optional.of(submittedTender()));

        assertThatThrownBy(() -> service().removePersonnel(TENANT, person.getId())).isInstanceOf(IllegalStateException.class);
        org.mockito.Mockito.verify(personnelRepository, org.mockito.Mockito.never()).delete(person);
    }

    @Test
    @DisplayName("key personnel can still be removed while the tender is being prepared")
    void removePersonnel_whilePreparing_deletes() {
        UUID tenderId = UUID.randomUUID();
        var person = TenderPersonnel.create(TENANT, tenderId, UUID.randomUUID(), "Site Manager", USER);
        when(personnelRepository.findByIdForTenant(TENANT, person.getId())).thenReturn(Optional.of(person));
        when(tenderRepository.findByIdForTenant(TENANT, tenderId)).thenReturn(Optional.of(sampleTender()));

        service().removePersonnel(TENANT, person.getId());
        org.mockito.Mockito.verify(trail).record(org.mockito.ArgumentMatchers.eq(TENANT), org.mockito.ArgumentMatchers.eq("TENDER_PERSONNEL_REMOVED"),
                org.mockito.ArgumentMatchers.eq("TENDER"), org.mockito.ArgumentMatchers.eq(tenderId), org.mockito.ArgumentMatchers.anyMap(), org.mockito.ArgumentMatchers.isNull());

        org.mockito.Mockito.verify(personnelRepository).delete(person);
    }
}
