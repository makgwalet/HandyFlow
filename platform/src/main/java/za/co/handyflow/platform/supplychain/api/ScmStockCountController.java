package za.co.handyflow.platform.supplychain.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.supplychain.application.internal.StockCountService;
import za.co.handyflow.platform.supplychain.dto.StockCountDtos.*;

import java.util.List;
import java.util.UUID;

/**
 * SC4: stock counts and variance approval. Counting needs SCM_COUNT; approving or rejecting a variance needs SCM_VARIANCE_APPROVE and can never be
 * done by the person who counted the line (checked in the service). SCM_ADMIN holds both, as on the other Supply Chain controllers.
 * A blind count's expected quantity is left out by the service for anyone who is not a reviewer; the reviewer test below decides who that is.
 */
@RestController
@RequestMapping("/api/v1/supply-chain/stock-counts")
@RequiredArgsConstructor
@Tag(name = "Supply Chain", description = "Stock counts and variance approval")
public class ScmStockCountController {

    private static final String CAN_READ    = "hasAnyAuthority('SCM_READ','SCM_COUNT','SCM_VARIANCE_APPROVE','SCM_ADMIN')";
    private static final String CAN_COUNT   = "hasAnyAuthority('SCM_COUNT','SCM_ADMIN')";
    private static final String CAN_APPROVE = "hasAnyAuthority('SCM_VARIANCE_APPROVE','SCM_ADMIN')";

    private final FeatureGuard featureGuard;
    private final StockCountService service;

    private static TenantId tenant() { return TenantContext.getTenantIdAsObject(); }
    private static <T> ResponseEntity<ApiResponse<T>> ok(String m, T body) { return ResponseEntity.ok(ApiResponse.success(m, body)); }

    /** Module entitlement: a company whose plan does not include Supply Chain cannot reach any endpoint here. */
    @ModelAttribute
    void requireSupplyChainModule() { featureGuard.requireModule("supply_chain"); }

    /** True for someone who may approve variances, who is allowed to see a blind count's expected quantities. */
    static boolean isReviewer() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getAuthorities().stream()
                .anyMatch(a -> "SCM_VARIANCE_APPROVE".equals(a.getAuthority()) || "SCM_ADMIN".equals(a.getAuthority()));
    }

    @GetMapping
    @PreAuthorize(CAN_READ)
    @Operation(summary = "The 100 most recent counts")
    public ResponseEntity<ApiResponse<List<CountSummary>>> list() { return ok("Success", service.recent(tenant())); }

    @GetMapping("/review")
    @PreAuthorize(CAN_APPROVE)
    @Operation(summary = "Lines waiting for a manager, oldest first")
    public ResponseEntity<ApiResponse<List<LineView>>> waiting() { return ok("Success", service.waitingForReview(tenant())); }

    @GetMapping("/investigate")
    @PreAuthorize(CAN_APPROVE)
    @Operation(summary = "Rejected variances whose item has not been counted again since")
    public ResponseEntity<ApiResponse<List<LineView>>> investigate() { return ok("Success", service.toInvestigate(tenant())); }

    @GetMapping("/policy")
    @PreAuthorize(CAN_READ)
    public ResponseEntity<ApiResponse<PolicyView>> policy() { return ok("Success", service.policy(tenant())); }

    @PutMapping("/policy")
    @PreAuthorize(CAN_APPROVE)
    @Operation(summary = "Change the variance threshold (never below zero) and how many counts make a variance repeated. Audited.")
    public ResponseEntity<ApiResponse<PolicyView>> updatePolicy(@RequestBody UpdatePolicy req) {
        return ok("Count settings saved", service.updatePolicy(tenant(), TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName(), req));
    }

    @GetMapping("/{id}")
    @PreAuthorize(CAN_READ)
    @Operation(summary = "One count. On a blind draft the expected quantity, variance and verdict are left out unless the caller can approve variances.")
    public ResponseEntity<ApiResponse<CountView>> get(@PathVariable UUID id) { return ok("Success", service.get(tenant(), id, isReviewer())); }

    @PostMapping
    @PreAuthorize(CAN_COUNT)
    @Operation(summary = "Open a count of one location, with a snapshot of expected quantity and average cost for each item")
    public ResponseEntity<ApiResponse<CountView>> create(@RequestBody CreateCount req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Count opened",
                service.create(tenant(), TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName(), req)));
    }

    @PutMapping("/{id}/counts")
    @PreAuthorize(CAN_COUNT)
    @Operation(summary = "Record counted quantities on a draft count. A difference needs a reason.")
    public ResponseEntity<ApiResponse<CountView>> record(@PathVariable UUID id, @RequestBody RecordCounts req) {
        return ok("Counts saved", service.recordCounts(tenant(), TenantContext.getCurrentUserId(), id, req));
    }

    @PostMapping("/{id}/submit")
    @PreAuthorize(CAN_COUNT)
    @Operation(summary = "Submit a count. Differences below the threshold are applied now; the rest wait for a manager. Refused if any item is uncounted or stock has moved too far.")
    public ResponseEntity<ApiResponse<CountView>> submit(@PathVariable UUID id) {
        return ok("Count submitted", service.submit(tenant(), TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName(), id));
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize(CAN_COUNT)
    @Operation(summary = "Cancel a draft count")
    public ResponseEntity<ApiResponse<CountView>> cancel(@PathVariable UUID id) { return ok("Count cancelled", service.cancel(tenant(), id)); }

    @PostMapping("/lines/{lineId}/approve")
    @PreAuthorize(CAN_APPROVE)
    @Operation(summary = "Approve a variance: adds it to what is on hand now. Refused (409) for the person who counted it.")
    public ResponseEntity<ApiResponse<CountView>> approve(@PathVariable UUID lineId, @RequestBody(required = false) ReviewNote req) {
        return ok("Variance approved", service.approve(tenant(), TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName(), lineId, req == null ? null : req.note()));
    }

    @PostMapping("/lines/{lineId}/reject")
    @PreAuthorize(CAN_APPROVE)
    @Operation(summary = "Reject a variance and send it back for investigation. A note is required. Stock is not changed.")
    public ResponseEntity<ApiResponse<CountView>> reject(@PathVariable UUID lineId, @RequestBody ReviewNote req) {
        return ok("Variance rejected", service.reject(tenant(), TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName(), lineId, req == null ? null : req.note()));
    }
}
