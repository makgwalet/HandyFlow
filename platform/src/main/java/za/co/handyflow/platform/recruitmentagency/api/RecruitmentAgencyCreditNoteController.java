package za.co.handyflow.platform.recruitmentagency.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.recruitmentagency.application.internal.RecruitmentAgencyCreditNoteService;
import za.co.handyflow.platform.recruitmentagency.dto.CreditNoteResponse;
import za.co.handyflow.platform.recruitmentagency.dto.IssueCreditNoteRequest;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

/** Credit notes against placement-fee invoices. */
@RestController
@RequestMapping("/api/v1/recruitment-agency")
@RequiredArgsConstructor
@Tag(name = "Recruitment Agency credit notes", description = "Credit placement-fee invoices, e.g. after a guarantee failure")
public class RecruitmentAgencyCreditNoteController {

    private final RecruitmentAgencyCreditNoteService service;
    private final FeatureGuard featureGuard;

    @GetMapping("/invoices/{invoiceId}/credit-notes")
    @PreAuthorize("hasAnyAuthority('RECRUITMENTAGENCY_READ','RECRUITMENTAGENCY_MANAGE','RECRUITMENTAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<List<CreditNoteResponse>>> list(@PathVariable UUID invoiceId) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success(service.list(TenantContext.getTenantIdAsObject(), invoiceId)));
    }

    @PostMapping("/invoices/{invoiceId}/credit-notes")
    @PreAuthorize("hasAnyAuthority('RECRUITMENTAGENCY_BILLING_MANAGE','RECRUITMENTAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<CreditNoteResponse>> issue(@PathVariable UUID invoiceId, @Valid @RequestBody IssueCreditNoteRequest req) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Credit note issued",
                service.issue(TenantContext.getTenantIdAsObject(), invoiceId, req,
                        TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName())));
    }
}
