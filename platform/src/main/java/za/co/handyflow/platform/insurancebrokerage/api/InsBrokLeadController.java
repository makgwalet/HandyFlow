package za.co.handyflow.platform.insurancebrokerage.api;

import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.insurancebrokerage.application.internal.InsBrokLeadService;
import za.co.handyflow.platform.insurancebrokerage.dto.InsBrokLabelPick;
import za.co.handyflow.platform.insurancebrokerage.dto.InsBrokLeadLostRequest;
import za.co.handyflow.platform.insurancebrokerage.dto.InsBrokLeadRequest;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Leads and the pipeline. Anyone with a brokerage role can read; managers work them. */
@RestController
@RequestMapping("/api/v1/insurance-brokerage")
@RequiredArgsConstructor
public class InsBrokLeadController {

    private final InsBrokLeadService service;
    private final FeatureGuard featureGuard;

    @GetMapping("/leads")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_READ','INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Lists leads, optionally only open, won or lost ones")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> list(@RequestParam(required = false) String status) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success(service.list(TenantContext.getTenantIdAsObject(), status)));
    }

    @PostMapping("/leads")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Adds a lead")
    public ResponseEntity<ApiResponse<UUID>> create(@RequestBody InsBrokLeadRequest r) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success("Lead added", service.create(TenantContext.getTenantIdAsObject(), r.name(), r.leadType(), r.contactName(),
                r.email(), r.phone(), r.source(), r.interest(), r.expectedPremium(), r.notes(), TenantContext.getCurrentUserId())));
    }

    @PutMapping("/leads/{id}")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Changes an open lead")
    public ResponseEntity<ApiResponse<Void>> update(@PathVariable UUID id, @RequestBody InsBrokLeadRequest r) {
        featureGuard.requireModule("insurancebrokerage");
        service.update(TenantContext.getTenantIdAsObject(), id, r.name(), r.leadType(), r.contactName(), r.email(), r.phone(), r.source(), r.interest(), r.expectedPremium(), r.notes());
        return ResponseEntity.ok(ApiResponse.success("Lead saved", null));
    }

    @PutMapping("/leads/{id}/stage")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Moves an open lead to a pipeline stage")
    public ResponseEntity<ApiResponse<Void>> stage(@PathVariable UUID id, @RequestBody InsBrokLabelPick req) {
        featureGuard.requireModule("insurancebrokerage");
        service.setStage(TenantContext.getTenantIdAsObject(), id, req.labelId());
        return ResponseEntity.ok(ApiResponse.success("Stage saved", null));
    }

    @PostMapping("/leads/{id}/lost")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Marks a lead as lost")
    public ResponseEntity<ApiResponse<Void>> lost(@PathVariable UUID id, @RequestBody InsBrokLeadLostRequest req) {
        featureGuard.requireModule("insurancebrokerage");
        service.markLost(TenantContext.getTenantIdAsObject(), id, req.reason());
        return ResponseEntity.ok(ApiResponse.success("Lead marked lost", null));
    }

    @PostMapping("/leads/{id}/won")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Marks a lead as won and creates a client from it")
    public ResponseEntity<ApiResponse<UUID>> won(@PathVariable UUID id) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success("Lead won and client created", service.markWon(TenantContext.getTenantIdAsObject(), id)));
    }
}
