package za.co.handyflow.platform.recruitmentagency.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.recruitmentagency.application.internal.RecruitmentAgencyRefundService;
import za.co.handyflow.platform.recruitmentagency.dto.RefundDtos.RecordRefundRequest;
import za.co.handyflow.platform.recruitmentagency.dto.RefundDtos.RefundResponse;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

/** Refunds paid back to a client after a paid invoice was credited. */
@RestController
@RequestMapping("/api/v1/recruitment-agency")
@RequiredArgsConstructor
@Tag(name = "Recruitment Agency refunds", description = "Pay a client back after a credited, paid invoice")
public class RecruitmentAgencyRefundController {

    private final RecruitmentAgencyRefundService service;
    private final FeatureGuard featureGuard;

    @GetMapping("/invoices/{invoiceId}/refunds")
    @PreAuthorize("hasAnyAuthority('RECRUITMENTAGENCY_READ','RECRUITMENTAGENCY_MANAGE','RECRUITMENTAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<List<RefundResponse>>> list(@PathVariable UUID invoiceId) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success(service.list(TenantContext.getTenantIdAsObject(), invoiceId)));
    }

    @PostMapping("/invoices/{invoiceId}/refunds")
    @PreAuthorize("hasAnyAuthority('RECRUITMENTAGENCY_BILLING_MANAGE','RECRUITMENTAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<RefundResponse>> record(@PathVariable UUID invoiceId, @Valid @RequestBody RecordRefundRequest req) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Refund recorded",
                service.record(TenantContext.getTenantIdAsObject(), invoiceId, req,
                        TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName())));
    }
}
