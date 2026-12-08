package za.co.handyflow.platform.organisation.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.organisation.application.internal.EntityService;
import za.co.handyflow.platform.organisation.application.internal.EntityService.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/organisation")
@RequiredArgsConstructor
@Tag(name = "Organisation - entities", description = "Organisations, legal entities, business units, relationships and assignments. A platform foundation shared by every module.")
public class EntityController {
    private final EntityService service;

    public record OrganisationBody(String name, String code) {}
    public record StatusBody(String status, String reason) {}
    public record UnitBody(UUID parentUnitId, String name, String code) {}
    public record UnitStatusBody(boolean active) {}
    public record RelationshipBody(UUID fromEntityId, UUID toEntityId, String relationshipType, BigDecimal ownershipPercent, LocalDate effectiveFrom, LocalDate effectiveTo, String note) {}
    public record EndBody(LocalDate on) {}
    public record AssignmentBody(UUID userId, String scopeType, UUID scopeId, String roleLabel, LocalDate effectiveFrom, LocalDate effectiveTo) {}

    private static <T> ResponseEntity<ApiResponse<T>> ok(T t) { return ResponseEntity.ok(ApiResponse.success(t)); }

    @GetMapping("/organisations")
    @PreAuthorize("hasAuthority('ENTITY_READ')")
    @Operation(summary = "The organisations of this business. A default one exists for every business.")
    public ResponseEntity<ApiResponse<List<Organisation>>> organisations() { return ok(service.organisations(TenantContext.getTenantIdAsObject())); }

    @PostMapping("/organisations")
    @PreAuthorize("hasAuthority('ENTITY_MANAGE')")
    @Operation(summary = "Add an organisation")
    public ResponseEntity<ApiResponse<List<Organisation>>> createOrganisation(@RequestBody OrganisationBody b) {
        return ok(service.createOrganisation(TenantContext.getTenantIdAsObject(), b.name(), b.code(), TenantContext.getCurrentUserId()));
    }

    @GetMapping("/legal-entities")
    @PreAuthorize("hasAuthority('ENTITY_READ')")
    @Operation(summary = "Legal entities, optionally only those with one status")
    public ResponseEntity<ApiResponse<List<LegalEntity>>> entities(@RequestParam(required = false) String status) { return ok(service.entities(TenantContext.getTenantIdAsObject(), status)); }

    @GetMapping("/legal-entities/{id}")
    @PreAuthorize("hasAuthority('ENTITY_READ')")
    @Operation(summary = "One legal entity")
    public ResponseEntity<ApiResponse<LegalEntity>> entity(@PathVariable UUID id) { return ok(service.entity(TenantContext.getTenantIdAsObject(), id)); }

    @PostMapping("/legal-entities")
    @PreAuthorize("hasAuthority('ENTITY_MANAGE')")
    @Operation(summary = "Add a legal entity. The registration number is kept with the country that issued it.")
    public ResponseEntity<ApiResponse<LegalEntity>> createEntity(@RequestBody EntityInput in) { return ok(service.createEntity(TenantContext.getTenantIdAsObject(), in, TenantContext.getCurrentUserId())); }

    @PutMapping("/legal-entities/{id}")
    @PreAuthorize("hasAuthority('ENTITY_MANAGE')")
    @Operation(summary = "Change a legal entity")
    public ResponseEntity<ApiResponse<LegalEntity>> updateEntity(@PathVariable UUID id, @RequestBody EntityInput in) { return ok(service.updateEntity(TenantContext.getTenantIdAsObject(), id, in, TenantContext.getCurrentUserId())); }

    @PostMapping("/legal-entities/{id}/status")
    @PreAuthorize("hasAuthority('ENTITY_MANAGE')")
    @Operation(summary = "Move a legal entity to dormant, dissolved or sold, or back to active from dormant. Needs a reason; recorded in its history.")
    public ResponseEntity<ApiResponse<LegalEntity>> status(@PathVariable UUID id, @RequestBody StatusBody b) { return ok(service.changeStatus(TenantContext.getTenantIdAsObject(), id, b.status(), b.reason(), TenantContext.getCurrentUserId())); }

    @GetMapping("/legal-entities/{id}/history")
    @PreAuthorize("hasAuthority('ENTITY_READ')")
    @Operation(summary = "Status history of a legal entity")
    public ResponseEntity<ApiResponse<List<StatusChange>>> history(@PathVariable UUID id) { return ok(service.history(TenantContext.getTenantIdAsObject(), id)); }

    @GetMapping("/business-units")
    @PreAuthorize("hasAuthority('ENTITY_READ')")
    @Operation(summary = "Business units, optionally of one legal entity")
    public ResponseEntity<ApiResponse<List<BusinessUnit>>> units(@RequestParam(required = false) UUID legalEntityId) { return ok(service.units(TenantContext.getTenantIdAsObject(), legalEntityId)); }

    @PostMapping("/legal-entities/{id}/business-units")
    @PreAuthorize("hasAuthority('ENTITY_MANAGE')")
    @Operation(summary = "Add a business unit to a legal entity")
    public ResponseEntity<ApiResponse<List<BusinessUnit>>> createUnit(@PathVariable UUID id, @RequestBody UnitBody b) {
        return ok(service.createUnit(TenantContext.getTenantIdAsObject(), id, b.parentUnitId(), b.name(), b.code(), TenantContext.getCurrentUserId()));
    }

    @PostMapping("/business-units/{id}/status")
    @PreAuthorize("hasAuthority('ENTITY_MANAGE')")
    @Operation(summary = "Make a business unit active or inactive")
    public ResponseEntity<ApiResponse<List<BusinessUnit>>> unitStatus(@PathVariable UUID id, @RequestBody UnitStatusBody b) { return ok(service.setUnitStatus(TenantContext.getTenantIdAsObject(), id, b.active(), TenantContext.getCurrentUserId())); }

    @GetMapping("/relationships")
    @PreAuthorize("hasAuthority('ENTITY_READ')")
    @Operation(summary = "Relationships between legal entities, optionally those touching one entity")
    public ResponseEntity<ApiResponse<List<Relationship>>> relationships(@RequestParam(required = false) UUID entityId) { return ok(service.relationships(TenantContext.getTenantIdAsObject(), entityId)); }

    @PostMapping("/relationships")
    @PreAuthorize("hasAuthority('ENTITY_MANAGE')")
    @Operation(summary = "Record a relationship between two legal entities")
    public ResponseEntity<ApiResponse<List<Relationship>>> addRelationship(@RequestBody RelationshipBody b) {
        return ok(service.addRelationship(TenantContext.getTenantIdAsObject(), b.fromEntityId(), b.toEntityId(), b.relationshipType(), b.ownershipPercent(), b.effectiveFrom(), b.effectiveTo(), b.note(), TenantContext.getCurrentUserId()));
    }

    @PostMapping("/relationships/{id}/end")
    @PreAuthorize("hasAuthority('ENTITY_MANAGE')")
    @Operation(summary = "End a relationship on a date. The record stays.")
    public ResponseEntity<ApiResponse<List<Relationship>>> endRelationship(@PathVariable UUID id, @RequestBody EndBody b) {
        return ok(service.endRelationship(TenantContext.getTenantIdAsObject(), id, b.on() == null ? LocalDate.now() : b.on(), TenantContext.getCurrentUserId()));
    }

    @GetMapping("/assignments")
    @PreAuthorize("hasAuthority('ENTITY_MANAGE')")
    @Operation(summary = "Who is assigned to which organisation, legal entity or business unit")
    public ResponseEntity<ApiResponse<List<Assignment>>> assignments(@RequestParam(required = false) UUID userId, @RequestParam(required = false) String scopeType, @RequestParam(required = false) UUID scopeId) {
        return ok(service.assignments(TenantContext.getTenantIdAsObject(), userId, scopeType, scopeId));
    }

    @PostMapping("/assignments")
    @PreAuthorize("hasAuthority('ENTITY_MANAGE')")
    @Operation(summary = "Assign a person to an organisation, legal entity or business unit. An assignment covers that level and the ones beneath it.")
    public ResponseEntity<ApiResponse<List<Assignment>>> assign(@RequestBody AssignmentBody b) {
        return ok(service.assign(TenantContext.getTenantIdAsObject(), b.userId(), b.scopeType(), b.scopeId(), b.roleLabel(), b.effectiveFrom(), b.effectiveTo(), TenantContext.getCurrentUserId()));
    }

    @DeleteMapping("/assignments/{id}")
    @PreAuthorize("hasAuthority('ENTITY_MANAGE')")
    @Operation(summary = "End an assignment. The record stays, marked ended.")
    public ResponseEntity<ApiResponse<Void>> endAssignment(@PathVariable UUID id) {
        service.endAssignment(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId());
        return ok(null);
    }
}
