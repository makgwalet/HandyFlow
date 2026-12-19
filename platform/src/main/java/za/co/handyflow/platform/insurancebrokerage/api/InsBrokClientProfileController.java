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
import za.co.handyflow.platform.insurancebrokerage.application.internal.InsBrokClientProfileService;
import za.co.handyflow.platform.insurancebrokerage.dto.InsBrokCommRequest;
import za.co.handyflow.platform.insurancebrokerage.dto.InsBrokLabelPick;
import za.co.handyflow.platform.insurancebrokerage.dto.InsBrokLabelRequest;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Client stages, segments and the contact log. Anyone with a brokerage role can read; managers work them; admins set up the names. */
@RestController
@RequestMapping("/api/v1/insurance-brokerage")
@RequiredArgsConstructor
public class InsBrokClientProfileController {

    private final InsBrokClientProfileService service;
    private final FeatureGuard featureGuard;

    @GetMapping("/client-labels")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_READ','INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Lists the stage and segment names the company uses")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> labels() {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success(service.labels(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/client-labels")
    @PreAuthorize("hasAuthority('INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Adds a stage or segment name")
    public ResponseEntity<ApiResponse<UUID>> addLabel(@RequestBody InsBrokLabelRequest req) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success("Name added", service.addLabel(TenantContext.getTenantIdAsObject(), req.kind(), req.name(), TenantContext.getCurrentUserId())));
    }

    @PostMapping("/client-labels/{id}/retire")
    @PreAuthorize("hasAuthority('INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Stops a stage or segment name being offered")
    public ResponseEntity<ApiResponse<Void>> retireLabel(@PathVariable UUID id) {
        featureGuard.requireModule("insurancebrokerage");
        service.retireLabel(TenantContext.getTenantIdAsObject(), id);
        return ResponseEntity.ok(ApiResponse.success("Name retired", null));
    }

    @GetMapping("/clients/{clientId}/profile")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_READ','INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Shows a client's stage, segments and open follow-ups")
    public ResponseEntity<ApiResponse<Map<String, Object>>> profile(@PathVariable UUID clientId) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success(service.profile(TenantContext.getTenantIdAsObject(), clientId)));
    }

    @PutMapping("/clients/{clientId}/stage")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Sets or clears a client's stage")
    public ResponseEntity<ApiResponse<Void>> setStage(@PathVariable UUID clientId, @RequestBody InsBrokLabelPick req) {
        featureGuard.requireModule("insurancebrokerage");
        service.setStage(TenantContext.getTenantIdAsObject(), clientId, req.labelId());
        return ResponseEntity.ok(ApiResponse.success("Stage saved", null));
    }

    @PostMapping("/clients/{clientId}/segments")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Puts a client in a segment")
    public ResponseEntity<ApiResponse<Void>> addSegment(@PathVariable UUID clientId, @RequestBody InsBrokLabelPick req) {
        featureGuard.requireModule("insurancebrokerage");
        service.addSegment(TenantContext.getTenantIdAsObject(), clientId, req.labelId(), TenantContext.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.success("Segment added", null));
    }

    @DeleteMapping("/clients/{clientId}/segments/{labelId}")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Takes a client out of a segment")
    public ResponseEntity<ApiResponse<Void>> removeSegment(@PathVariable UUID clientId, @PathVariable UUID labelId) {
        featureGuard.requireModule("insurancebrokerage");
        service.removeSegment(TenantContext.getTenantIdAsObject(), clientId, labelId);
        return ResponseEntity.ok(ApiResponse.success("Segment removed", null));
    }

    @GetMapping("/clients/{clientId}/communications")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_READ','INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Lists the contact notes for a client")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> comms(@PathVariable UUID clientId) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success(service.comms(TenantContext.getTenantIdAsObject(), clientId)));
    }

    @PostMapping("/clients/{clientId}/communications")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Adds a note about a contact with a client")
    public ResponseEntity<ApiResponse<UUID>> addComm(@PathVariable UUID clientId, @RequestBody InsBrokCommRequest req) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success("Note added", service.addComm(TenantContext.getTenantIdAsObject(), clientId, req.occurredOn(),
                req.channel(), req.summary(), req.followUpOn(), TenantContext.getCurrentUserId())));
    }

    @PostMapping("/communications/{id}/follow-up-done")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Marks a follow-up as done")
    public ResponseEntity<ApiResponse<Void>> followUpDone(@PathVariable UUID id) {
        featureGuard.requireModule("insurancebrokerage");
        service.followUpDone(TenantContext.getTenantIdAsObject(), id);
        return ResponseEntity.ok(ApiResponse.success("Follow-up done", null));
    }
}
