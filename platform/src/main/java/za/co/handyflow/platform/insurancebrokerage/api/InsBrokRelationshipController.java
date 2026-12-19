package za.co.handyflow.platform.insurancebrokerage.api;

import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.insurancebrokerage.application.internal.InsBrokRelationshipService;
import za.co.handyflow.platform.insurancebrokerage.dto.InsBrokContactRequest;
import za.co.handyflow.platform.insurancebrokerage.dto.InsBrokGroupMemberRequest;
import za.co.handyflow.platform.insurancebrokerage.dto.InsBrokGroupRequest;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The people around a client and groups of related clients. Reading is open to every brokerage role; changing needs manage or admin. */
@RestController
@RequestMapping("/api/v1/insurance-brokerage")
@RequiredArgsConstructor
public class InsBrokRelationshipController {

    private final InsBrokRelationshipService service;
    private final FeatureGuard featureGuard;

    @GetMapping("/clients/{clientId}/people")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_READ','INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Lists the people around a client")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> people(@PathVariable UUID clientId) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success(service.contacts(TenantContext.getTenantIdAsObject(), clientId)));
    }

    @PostMapping("/clients/{clientId}/people")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Adds a person to a client")
    public ResponseEntity<ApiResponse<UUID>> addPerson(@PathVariable UUID clientId, @RequestBody InsBrokContactRequest req) {
        featureGuard.requireModule("insurancebrokerage");
        UUID id = service.addContact(TenantContext.getTenantIdAsObject(), clientId, req.fullName(), req.role(), req.email(), req.phone(),
                req.preferredChannel(), Boolean.TRUE.equals(req.primary()), Boolean.TRUE.equals(req.authorisedToInstruct()), req.notes(),
                TenantContext.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.success("Person added", id));
    }

    @PutMapping("/people/{id}")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Changes a person's details")
    public ResponseEntity<ApiResponse<Void>> updatePerson(@PathVariable UUID id, @RequestBody InsBrokContactRequest req) {
        featureGuard.requireModule("insurancebrokerage");
        service.updateContact(TenantContext.getTenantIdAsObject(), id, req.fullName(), req.role(), req.email(), req.phone(),
                req.preferredChannel(), Boolean.TRUE.equals(req.primary()), Boolean.TRUE.equals(req.authorisedToInstruct()), req.notes());
        return ResponseEntity.ok(ApiResponse.success("Person saved", null));
    }

    @PostMapping("/people/{id}/end")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Ends a person's link to the client from today")
    public ResponseEntity<ApiResponse<Void>> endPerson(@PathVariable UUID id) {
        featureGuard.requireModule("insurancebrokerage");
        service.endContact(TenantContext.getTenantIdAsObject(), id);
        return ResponseEntity.ok(ApiResponse.success("Person ended", null));
    }

    @GetMapping("/clients/{clientId}/groups")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_READ','INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Lists the groups a client belongs to")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> groups(@PathVariable UUID clientId) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success(service.groupsForClient(TenantContext.getTenantIdAsObject(), clientId)));
    }

    @PostMapping("/client-groups")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Starts a group of related clients")
    public ResponseEntity<ApiResponse<UUID>> createGroup(@RequestBody InsBrokGroupRequest req) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success("Group started", service.createGroup(TenantContext.getTenantIdAsObject(), req.name(),
                req.groupType(), req.clientId(), req.memberRole(), TenantContext.getCurrentUserId())));
    }

    @PostMapping("/client-groups/{groupId}/members")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Adds a client to a group")
    public ResponseEntity<ApiResponse<Void>> addMember(@PathVariable UUID groupId, @RequestBody InsBrokGroupMemberRequest req) {
        featureGuard.requireModule("insurancebrokerage");
        service.addMember(TenantContext.getTenantIdAsObject(), groupId, req.clientId(), req.memberRole());
        return ResponseEntity.ok(ApiResponse.success("Client added to the group", null));
    }

    @DeleteMapping("/client-groups/{groupId}/members/{clientId}")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Takes a client out of a group")
    public ResponseEntity<ApiResponse<Void>> removeMember(@PathVariable UUID groupId, @PathVariable UUID clientId) {
        featureGuard.requireModule("insurancebrokerage");
        service.removeMember(TenantContext.getTenantIdAsObject(), groupId, clientId);
        return ResponseEntity.ok(ApiResponse.success("Client removed from the group", null));
    }
}
