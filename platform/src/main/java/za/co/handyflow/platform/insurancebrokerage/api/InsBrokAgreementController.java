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
import za.co.handyflow.platform.insurancebrokerage.application.internal.InsBrokCommissionAgreementService;
import za.co.handyflow.platform.insurancebrokerage.application.internal.InsBrokExpectedCommissionService;
import za.co.handyflow.platform.insurancebrokerage.dto.InsBrokAgreementRequest;
import za.co.handyflow.platform.insurancebrokerage.dto.InsBrokClawbackRequest;
import za.co.handyflow.platform.insurancebrokerage.dto.InsBrokEndAgreementRequest;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Insurer commission agreements (admin to change) and the commission each policy term is expected to earn (read). */
@RestController
@RequestMapping("/api/v1/insurance-brokerage")
@RequiredArgsConstructor
public class InsBrokAgreementController {

    private final InsBrokCommissionAgreementService agreementService;
    private final InsBrokExpectedCommissionService expectedService;
    private final FeatureGuard featureGuard;

    @GetMapping("/commission-agreements")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_READ','INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Lists insurer commission agreements")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> list(@RequestParam(required = false) UUID insurerId) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success(agreementService.list(TenantContext.getTenantIdAsObject(), insurerId)));
    }

    @PostMapping("/commission-agreements")
    @PreAuthorize("hasAuthority('INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Adds an insurer commission agreement")
    public ResponseEntity<ApiResponse<UUID>> create(@Valid @RequestBody InsBrokAgreementRequest req) {
        featureGuard.requireModule("insurancebrokerage");
        String line = req.lineOfBusiness() == null || req.lineOfBusiness().isBlank() ? null : req.lineOfBusiness().trim();
        UUID id = agreementService.create(TenantContext.getTenantIdAsObject(), req.insurerId(), line, req.ratePct(),
                req.effectiveFrom(), req.effectiveTo(), req.notes(), TenantContext.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.success("Agreement added", id));
    }

    @PostMapping("/commission-agreements/{id}/end")
    @PreAuthorize("hasAuthority('INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Ends an insurer commission agreement on a date")
    public ResponseEntity<ApiResponse<Void>> end(@PathVariable UUID id, @Valid @RequestBody InsBrokEndAgreementRequest req) {
        featureGuard.requireModule("insurancebrokerage");
        agreementService.end(TenantContext.getTenantIdAsObject(), id, req.endDate());
        return ResponseEntity.ok(ApiResponse.success("Agreement ended", null));
    }

    @GetMapping("/expected-commissions")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_READ','INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Lists the commission expected from insurers")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> expected(@RequestParam(required = false) UUID insurerId) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success(expectedService.list(TenantContext.getTenantIdAsObject(), insurerId)));
    }

    @GetMapping("/expected-commissions/{id}/clawbacks")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_READ','INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Lists clawbacks on an expected commission")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> clawbacks(@PathVariable UUID id) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success(expectedService.clawbacks(TenantContext.getTenantIdAsObject(), id)));
    }

    @GetMapping("/expected-commissions/{id}/clawback-proposal")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Suggests a clawback: the unexpired share of the term by days, from a date. A suggestion only; nothing is recorded or posted")
    public ResponseEntity<ApiResponse<za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokRules.ClawbackProposal>> clawbackProposal(
            @PathVariable UUID id, @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate asOf) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(ApiResponse.success(
                expectedService.clawbackProposal(TenantContext.getTenantIdAsObject(), id, asOf)));
    }

    @PostMapping("/expected-commissions/{id}/clawbacks")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Records commission an insurer takes back")
    public ResponseEntity<ApiResponse<UUID>> addClawback(@PathVariable UUID id, @Valid @RequestBody InsBrokClawbackRequest req) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success("Clawback recorded", expectedService.addClawback(
                TenantContext.getTenantIdAsObject(), id, req.amount(), req.reason(), TenantContext.getCurrentUserId())));
    }

    @DeleteMapping("/clawbacks/{clawbackId}")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Withdraws a clawback entered by mistake")
    public ResponseEntity<ApiResponse<Void>> withdraw(@PathVariable UUID clawbackId) {
        featureGuard.requireModule("insurancebrokerage");
        expectedService.withdrawClawback(TenantContext.getTenantIdAsObject(), clawbackId, TenantContext.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.success("Clawback withdrawn", null));
    }

    @GetMapping("/commission-invoices-to-review")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_READ','INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Lists commission invoices whose policy was cancelled or has lapsed")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> toReview() {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success(expectedService.invoicesToReview(TenantContext.getTenantIdAsObject())));
    }
}
