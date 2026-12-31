package za.co.handyflow.platform.legalpractice.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.legalpractice.application.internal.LpPostingService;
import za.co.handyflow.platform.legalpractice.dto.PostingDtos.ChangePosting;
import za.co.handyflow.platform.legalpractice.dto.PostingDtos.Posting;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

@RestController
@RequestMapping("/api/v1/legal-practice/posting")
@RequiredArgsConstructor
@Tag(name = "Legal Practice - Ledger", description = "How invoices and payments reach the firm's own books")
public class LpPostingController {

    private final LpPostingService posting;
    private final FeatureGuard featureGuard;

    @GetMapping
    @PreAuthorize("hasAnyAuthority('LEGALPRACTICE_MANAGE','LEGALPRACTICE_ADMIN')")
    @Operation(summary = "The firm's ledger rule, the bank accounts a payment can go to, and what is missing or wrong in the ledger")
    public ResponseEntity<ApiResponse<Posting>> get() {
        featureGuard.requireModule("legalpractice");
        return ResponseEntity.ok(ApiResponse.success(posting.get(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping
    @PreAuthorize("hasAuthority('LEGALPRACTICE_ADMIN')")
    @Operation(summary = "ISSUE: post when an invoice is issued and paid. NONE: post nothing. There is no way back to the old entries")
    public ResponseEntity<ApiResponse<Posting>> change(@Valid @RequestBody ChangePosting request) {
        featureGuard.requireModule("legalpractice");
        TenantId firm = TenantContext.getTenantIdAsObject();
        posting.change(firm, request.rule(), request.businessBankAccountId(), TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName());
        return ResponseEntity.ok(ApiResponse.success("Ledger rule changed", posting.get(firm)));
    }

    @PostMapping("/catch-up")
    @PreAuthorize("hasAuthority('LEGALPRACTICE_ADMIN')")
    @Operation(summary = "Post what is missing, for example after an account was added. Safe to repeat")
    public ResponseEntity<ApiResponse<Posting>> catchUp() {
        featureGuard.requireModule("legalpractice");
        TenantId firm = TenantContext.getTenantIdAsObject();
        posting.catchUp(firm);
        return ResponseEntity.ok(ApiResponse.success("Checked", posting.get(firm)));
    }
}
