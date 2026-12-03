package za.co.handyflow.platform.accountant.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.accountant.application.internal.RiskRuleService;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

/** Versioned client-risk rules, the named compliance officer, and approval. */
@RestController
@RequestMapping("/api/v1/accountant/risk-rules")
@RequiredArgsConstructor
@Tag(name = "Accountant - risk rules")
public class AccountantRiskRuleController {

    private final RiskRuleService rules;

    public record ProposeRequest(LocalDate effectiveFrom, String summary, Map<String, Integer> points, Integer mediumFrom, Integer highFrom, String highRiskCountries) {}
    public record OfficerRequest(String name, String appointmentRef, UUID userId) {}
    public record ApproveRequest(LocalDate approvedOn) {}
    public record RejectRequest(String reason) {}

    private static <T> ResponseEntity<ApiResponse<T>> ok(String m, T body) { return ResponseEntity.ok(ApiResponse.success(m, body)); }

    @GetMapping
    @PreAuthorize("hasAuthority('ACCOUNTANT_FICA_PROFILE_READ')")
    @Operation(summary = "Risk rule versions, which is approved and in force, the named compliance officer, and the built-in default weights")
    public ResponseEntity<ApiResponse<RiskRuleService.Overview>> overview() {
        return ok("Success", rules.overview(TenantContext.getTenantIdAsObject(), LocalDate.now()));
    }

    @PutMapping("/officer")
    @PreAuthorize("hasAuthority('ACCOUNTANT_RISK_RULES_MANAGE')")
    @Operation(summary = "Name the compliance officer. Risk rules cannot be approved until this is done")
    public ResponseEntity<ApiResponse<RiskRuleService.Officer>> officer(@RequestBody OfficerRequest r) {
        return ok("Saved", rules.nameOfficer(TenantContext.getTenantIdAsObject(), r.name(), r.appointmentRef(), r.userId(), TenantContext.getCurrentUserId()));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('ACCOUNTANT_RISK_RULES_MANAGE')")
    @Operation(summary = "Propose a new version of the risk rules (a draft)")
    public ResponseEntity<ApiResponse<RiskRuleService.RuleSet>> propose(@RequestBody ProposeRequest r) {
        return ok("Draft created", rules.propose(TenantContext.getTenantIdAsObject(), r.effectiveFrom(), r.summary(), r.points(), r.mediumFrom(), r.highFrom(),
                r.highRiskCountries(), TenantContext.getCurrentUserId(), LocalDate.now()));
    }

    @PostMapping("/{id}/submit")
    @PreAuthorize("hasAuthority('ACCOUNTANT_RISK_RULES_MANAGE')")
    @Operation(summary = "Submit a draft for approval")
    public ResponseEntity<ApiResponse<RiskRuleService.RuleSet>> submit(@PathVariable UUID id) {
        return ok("Submitted", rules.submit(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId(), LocalDate.now()));
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAuthority('ACCOUNTANT_RISK_RULES_APPROVE')")
    @Operation(summary = "Approve a submitted rule set. Needs a named compliance officer; the proposer cannot approve")
    public ResponseEntity<ApiResponse<RiskRuleService.RuleSet>> approve(@PathVariable UUID id, @RequestBody ApproveRequest r) {
        return ok("Approved", rules.approve(TenantContext.getTenantIdAsObject(), id, r.approvedOn(), TenantContext.getCurrentUserId(), LocalDate.now()));
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAuthority('ACCOUNTANT_RISK_RULES_APPROVE')")
    @Operation(summary = "Reject a submitted rule set, with a reason")
    public ResponseEntity<ApiResponse<RiskRuleService.RuleSet>> reject(@PathVariable UUID id, @RequestBody RejectRequest r) {
        return ok("Rejected", rules.reject(TenantContext.getTenantIdAsObject(), id, r.reason(), TenantContext.getCurrentUserId(), LocalDate.now()));
    }
}
