package za.co.handyflow.platform.insurance.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.insurance.application.internal.InsPremiumService;
import za.co.handyflow.platform.insurance.application.internal.InsReviewService;
import za.co.handyflow.platform.insurance.dto.InsPremiumDtos.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Premium calendar and yearly sum-insured review. */
@RestController
@RequestMapping("/api/v1/insurance")
@RequiredArgsConstructor
@Tag(name = "Insurance", description = "Premium calendar and sum-insured review")
public class InsPremiumController {

    private final InsPremiumService premiums;
    private final InsReviewService reviews;
    private final FeatureGuard featureGuard;

    private static <T> ResponseEntity<ApiResponse<T>> ok(T body) { return ResponseEntity.ok(ApiResponse.success(body)); }

    @GetMapping("/premiums")
    @PreAuthorize(InsPermissions.PREMIUM_READ)
    public ResponseEntity<ApiResponse<List<InstalmentResponse>>> list(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                                      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                                                      @RequestParam(required = false) String state, @RequestParam(required = false) UUID policyId) {
        featureGuard.requireModule("insurance");
        return ok(premiums.list(TenantContext.getTenantIdAsObject(), from, to, state, policyId));
    }

    @GetMapping("/premiums/totals")
    @PreAuthorize(InsPermissions.PREMIUM_READ)
    public ResponseEntity<ApiResponse<PremiumTotals>> premiumTotals() {
        featureGuard.requireModule("insurance");
        return ok(premiums.totals(TenantContext.getTenantIdAsObject()));
    }

    @GetMapping("/premiums/export")
    @PreAuthorize(InsPermissions.EXPORT)
    public ResponseEntity<byte[]> export(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        featureGuard.requireModule("insurance");
        byte[] body = premiums.csv(TenantContext.getTenantIdAsObject(), from, to).getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("insurance-premiums.csv").build().toString())
                .header("X-Content-Type-Options", "nosniff").body(body);
    }

    @PostMapping("/premiums/{id}/pay")
    @PreAuthorize(InsPermissions.PREMIUM_MANAGE)
    public ResponseEntity<ApiResponse<InstalmentResponse>> pay(@PathVariable UUID id, @Valid @RequestBody PayRequest req) {
        featureGuard.requireModule("insurance");
        return ok(premiums.markPaid(TenantContext.getTenantIdAsObject(), id, req));
    }

    @PostMapping("/premiums/{id}/unpay")
    @PreAuthorize(InsPermissions.PREMIUM_MANAGE)
    public ResponseEntity<ApiResponse<InstalmentResponse>> unpay(@PathVariable UUID id) {
        featureGuard.requireModule("insurance");
        return ok(premiums.markUnpaid(TenantContext.getTenantIdAsObject(), id));
    }

    @PostMapping("/premiums/{id}/bill")
    @PreAuthorize(InsPermissions.PREMIUM_MANAGE)
    public ResponseEntity<ApiResponse<InstalmentResponse>> sendToPayables(@PathVariable UUID id) {
        featureGuard.requireModule("insurance");
        return ok(premiums.sendToPayables(TenantContext.getTenantIdAsObject(), id));
    }

    @PostMapping("/premiums/{id}/post")
    @PreAuthorize(InsPermissions.PREMIUM_MANAGE)
    public ResponseEntity<ApiResponse<InstalmentResponse>> postAgain(@PathVariable UUID id) {
        featureGuard.requireModule("insurance");
        return ok(premiums.postAgain(TenantContext.getTenantIdAsObject(), id));
    }

    @GetMapping("/reviews/due")
    @PreAuthorize(InsPermissions.POLICY_READ)
    public ResponseEntity<ApiResponse<List<ReviewDueRow>>> reviewsDue() {
        featureGuard.requireModule("insurance");
        return ok(reviews.due(TenantContext.getTenantIdAsObject()));
    }

    @GetMapping("/reviews/totals")
    @PreAuthorize(InsPermissions.POLICY_READ)
    public ResponseEntity<ApiResponse<ReviewTotals>> reviewTotals() {
        featureGuard.requireModule("insurance");
        return ok(reviews.totals(TenantContext.getTenantIdAsObject()));
    }

    @GetMapping("/policies/{policyId}/reviews")
    @PreAuthorize(InsPermissions.POLICY_READ)
    public ResponseEntity<ApiResponse<List<ReviewResponse>>> history(@PathVariable UUID policyId) {
        featureGuard.requireModule("insurance");
        return ok(reviews.history(TenantContext.getTenantIdAsObject(), policyId));
    }

    @PostMapping("/policies/{policyId}/reviews")
    @PreAuthorize(InsPermissions.POLICY_MANAGE)
    public ResponseEntity<ApiResponse<ReviewResponse>> record(@PathVariable UUID policyId, @Valid @RequestBody ReviewRequest req) {
        featureGuard.requireModule("insurance");
        return ok(reviews.record(TenantContext.getTenantIdAsObject(), policyId, req));
    }
}
