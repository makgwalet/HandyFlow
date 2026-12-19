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
import za.co.handyflow.platform.insurancebrokerage.application.internal.InsBrokComplaintService;
import za.co.handyflow.platform.insurancebrokerage.dto.InsBrokComplaintMoveRequest;
import za.co.handyflow.platform.insurancebrokerage.dto.InsBrokComplaintRequest;
import za.co.handyflow.platform.insurancebrokerage.dto.InsBrokHandlerRequest;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The complaints register. Anyone with a brokerage role can read; managers log, assign and move complaints. */
@RestController
@RequestMapping("/api/v1/insurance-brokerage")
@RequiredArgsConstructor
public class InsBrokComplaintController {

    private final InsBrokComplaintService service;
    private final FeatureGuard featureGuard;

    @GetMapping("/complaints")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_READ','INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Lists complaints, optionally by status")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> list(@RequestParam(required = false) String status) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success(service.list(TenantContext.getTenantIdAsObject(), status)));
    }

    @PostMapping("/complaints")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Logs a client complaint")
    public ResponseEntity<ApiResponse<UUID>> create(@RequestBody InsBrokComplaintRequest r) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success("Complaint logged", service.create(TenantContext.getTenantIdAsObject(), r.clientId(), r.receivedOn(),
                r.subject(), r.details(), TenantContext.getCurrentUserId())));
    }

    @PutMapping("/complaints/{id}")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Changes a complaint that has not been taken up")
    public ResponseEntity<ApiResponse<Void>> update(@PathVariable UUID id, @RequestBody InsBrokComplaintRequest r) {
        featureGuard.requireModule("insurancebrokerage");
        service.update(TenantContext.getTenantIdAsObject(), id, r.receivedOn(), r.subject(), r.details());
        return ResponseEntity.ok(ApiResponse.success("Complaint saved", null));
    }

    @PutMapping("/complaints/{id}/handler")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Sets who is handling a complaint")
    public ResponseEntity<ApiResponse<Void>> handler(@PathVariable UUID id, @RequestBody InsBrokHandlerRequest r) {
        featureGuard.requireModule("insurancebrokerage");
        service.setHandler(TenantContext.getTenantIdAsObject(), id, r.handlerUserId());
        return ResponseEntity.ok(ApiResponse.success("Handler saved", null));
    }

    @PostMapping("/complaints/{id}/move")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Moves a complaint to the next step")
    public ResponseEntity<ApiResponse<Void>> move(@PathVariable UUID id, @RequestBody InsBrokComplaintMoveRequest r) {
        featureGuard.requireModule("insurancebrokerage");
        service.move(TenantContext.getTenantIdAsObject(), id, r.status(), r.note());
        return ResponseEntity.ok(ApiResponse.success("Saved", null));
    }
}
