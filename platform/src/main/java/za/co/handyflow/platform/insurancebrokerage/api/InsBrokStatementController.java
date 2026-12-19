package za.co.handyflow.platform.insurancebrokerage.api;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.insurancebrokerage.application.internal.InsBrokStatementService;
import za.co.handyflow.platform.insurancebrokerage.dto.InsBrokMatchRequest;
import za.co.handyflow.platform.insurancebrokerage.dto.InsBrokStatementLineRequest;
import za.co.handyflow.platform.insurancebrokerage.dto.InsBrokStatementLinesRequest;
import za.co.handyflow.platform.insurancebrokerage.dto.InsBrokStatementRequest;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Insurer commission statements: typed in, matched by a person to expected commission. Records only. */
@RestController
@RequestMapping("/api/v1/insurance-brokerage/statements")
@RequiredArgsConstructor
public class InsBrokStatementController {

    private final InsBrokStatementService statementService;
    private final FeatureGuard featureGuard;

    @GetMapping
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_READ','INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Lists insurer commission statements")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> list(@RequestParam(required = false) UUID insurerId) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success(statementService.list(TenantContext.getTenantIdAsObject(), insurerId)));
    }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Adds an insurer commission statement")
    public ResponseEntity<ApiResponse<UUID>> create(@Valid @RequestBody InsBrokStatementRequest req) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success("Statement added", statementService.create(TenantContext.getTenantIdAsObject(),
                req.insurerId(), req.reference(), req.statementDate(), req.periodFrom(), req.periodTo(), TenantContext.getCurrentUserId())));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_READ','INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Reads a statement with its lines and suggested matches")
    public ResponseEntity<ApiResponse<Map<String, Object>>> detail(@PathVariable UUID id) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success(statementService.detail(TenantContext.getTenantIdAsObject(), id)));
    }

    @GetMapping("/open-expected")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_READ','INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Lists open expected commission for an insurer")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> openExpected(@RequestParam UUID insurerId) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success(statementService.openExpected(TenantContext.getTenantIdAsObject(), insurerId)));
    }

    @PostMapping("/{id}/lines")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Adds a line to an open statement")
    public ResponseEntity<ApiResponse<UUID>> addLine(@PathVariable UUID id, @Valid @RequestBody InsBrokStatementLineRequest req) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success("Line added", statementService.addLine(TenantContext.getTenantIdAsObject(), id,
                req.policyNumber(), req.description(), req.amount())));
    }

    @PostMapping("/{id}/lines/bulk")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Adds the lines read from a statement file")
    public ResponseEntity<ApiResponse<Integer>> addLines(@PathVariable UUID id, @Valid @RequestBody InsBrokStatementLinesRequest req) {
        featureGuard.requireModule("insurancebrokerage");
        List<String> numbers = req.lines().stream().map(InsBrokStatementLineRequest::policyNumber).toList();
        List<String> descriptions = req.lines().stream().map(InsBrokStatementLineRequest::description).toList();
        List<java.math.BigDecimal> amounts = req.lines().stream().map(InsBrokStatementLineRequest::amount).toList();
        return ResponseEntity.ok(ApiResponse.success("Lines added", statementService.addLines(TenantContext.getTenantIdAsObject(), id, numbers, descriptions, amounts)));
    }

    @DeleteMapping("/{id}/lines/{lineId}")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Removes a line from an open statement")
    public ResponseEntity<ApiResponse<Void>> deleteLine(@PathVariable UUID id, @PathVariable UUID lineId) {
        featureGuard.requireModule("insurancebrokerage");
        statementService.deleteLine(TenantContext.getTenantIdAsObject(), id, lineId);
        return ResponseEntity.ok(ApiResponse.success("Line removed", null));
    }

    @PostMapping("/{id}/lines/{lineId}/match")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Confirms a match between a line and expected commission")
    public ResponseEntity<ApiResponse<Void>> match(@PathVariable UUID id, @PathVariable UUID lineId, @Valid @RequestBody InsBrokMatchRequest req) {
        featureGuard.requireModule("insurancebrokerage");
        statementService.match(TenantContext.getTenantIdAsObject(), id, lineId, req.expectedId(), TenantContext.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.success("Matched", null));
    }

    @PostMapping("/{id}/lines/{lineId}/unmatch")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Removes the match from a line")
    public ResponseEntity<ApiResponse<Void>> unmatch(@PathVariable UUID id, @PathVariable UUID lineId) {
        featureGuard.requireModule("insurancebrokerage");
        statementService.unmatch(TenantContext.getTenantIdAsObject(), id, lineId);
        return ResponseEntity.ok(ApiResponse.success("Match removed", null));
    }

    @PostMapping("/{id}/close")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Closes a statement so it can no longer change")
    public ResponseEntity<ApiResponse<Void>> close(@PathVariable UUID id) {
        featureGuard.requireModule("insurancebrokerage");
        statementService.close(TenantContext.getTenantIdAsObject(), id);
        return ResponseEntity.ok(ApiResponse.success("Statement closed", null));
    }
}
