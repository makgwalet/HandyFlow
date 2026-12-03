package za.co.handyflow.platform.accountant.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.accountant.application.internal.TaxRuleService;
import za.co.handyflow.platform.accountant.application.internal.TaxRuleService.Overview;
import za.co.handyflow.platform.accountant.application.internal.TaxRuleService.RuleSet;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.time.LocalDate;
import java.util.UUID;

/** Versioned tax rules and their approval by a named practitioner. */
@RestController
@RequestMapping("/api/v1/accountant/tax-rules")
@RequiredArgsConstructor
@Tag(name = "Accountant - tax rules")
public class AccountantTaxRuleController {

    private final TaxRuleService rules;

    public record ProposeRequest(String ruleKey, LocalDate effectiveFrom, String summary, String content) {}
    public record ApproveRequest(String reviewerName, String reviewerRegistration, LocalDate approvedOn, String legislativeReference) {}
    public record RejectRequest(String reason) {}

    private static <T> ResponseEntity<ApiResponse<T>> ok(String m, T body) { return ResponseEntity.ok(ApiResponse.success(m, body)); }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('ACCOUNTANT_PRACTICE_READ', 'ACCOUNTANT_READ')")
    @Operation(summary = "Tax rule versions, which are approved and in force, and whether the practice is still pending approval")
    public ResponseEntity<ApiResponse<Overview>> overview() {
        return ok("Success", rules.overview(TenantContext.getTenantIdAsObject(), LocalDate.now()));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('ACCOUNTANT_TAX_RULES_MANAGE')")
    @Operation(summary = "Propose a new version of the tax rules (a draft)")
    public ResponseEntity<ApiResponse<RuleSet>> propose(@RequestBody ProposeRequest r) {
        return ok("Draft created", rules.propose(TenantContext.getTenantIdAsObject(), r.ruleKey(), r.effectiveFrom(), r.summary(), r.content(),
                TenantContext.getCurrentUserId(), LocalDate.now()));
    }

    @PostMapping("/{id}/submit")
    @PreAuthorize("hasAuthority('ACCOUNTANT_TAX_RULES_MANAGE')")
    @Operation(summary = "Submit a draft for approval")
    public ResponseEntity<ApiResponse<RuleSet>> submit(@PathVariable UUID id) {
        return ok("Submitted", rules.submit(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId(), LocalDate.now()));
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAuthority('ACCOUNTANT_TAX_RULES_APPROVE')")
    @Operation(summary = "Approve a submitted rule set. Needs the reviewing practitioner's name and registration, the date and the legislative reference; the proposer cannot approve")
    public ResponseEntity<ApiResponse<RuleSet>> approve(@PathVariable UUID id, @RequestBody ApproveRequest r) {
        return ok("Approved", rules.approve(TenantContext.getTenantIdAsObject(), id, r.reviewerName(), r.reviewerRegistration(), r.approvedOn(),
                r.legislativeReference(), TenantContext.getCurrentUserId(), LocalDate.now()));
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAuthority('ACCOUNTANT_TAX_RULES_APPROVE')")
    @Operation(summary = "Reject a submitted rule set, with a reason")
    public ResponseEntity<ApiResponse<RuleSet>> reject(@PathVariable UUID id, @RequestBody RejectRequest r) {
        return ok("Rejected", rules.reject(TenantContext.getTenantIdAsObject(), id, r.reason(), TenantContext.getCurrentUserId(), LocalDate.now()));
    }
}
