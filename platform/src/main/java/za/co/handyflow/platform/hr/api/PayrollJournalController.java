package za.co.handyflow.platform.hr.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.hr.application.internal.PayrollJournalService;
import za.co.handyflow.platform.hr.dto.PayrollJournalDtos;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.security.Principal;
import java.util.UUID;

/** Posting a finalised pay run to Accounting. Choosing accounts is for payroll configurers; posting is for those who may finalise a run. */
@RestController
@RequestMapping("/api/v1/hr/accounting")
@RequiredArgsConstructor
@Tag(name = "Payroll journal", description = "Post a finalised pay run to Accounting as one journal")
public class PayrollJournalController {

    private final PayrollJournalService journals;

    @GetMapping("/settings")
    @PreAuthorize("T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canRead(authentication)")
    @Operation(summary = "Whether posting to Accounting is on, and the account chosen for each line")
    public ResponseEntity<ApiResponse<PayrollJournalDtos.Settings>> settings() {
        return ResponseEntity.ok(ApiResponse.success(journals.settings(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping("/settings")
    @PreAuthorize("T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canConfigure(authentication)")
    @Operation(summary = "Turn posting on or off and choose the accounts (each change is kept with a reason)")
    public ResponseEntity<ApiResponse<PayrollJournalDtos.Settings>> save(@RequestBody PayrollJournalDtos.SetSettings req, Principal principal) {
        return ResponseEntity.ok(ApiResponse.success("Saved", journals.save(TenantContext.getTenantIdAsObject(), req, user(principal))));
    }

    @GetMapping("/cost-centres")
    @PreAuthorize("T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canRead(authentication)")
    @Operation(summary = "The cost centres and the expense accounts each has for the journal")
    public ResponseEntity<ApiResponse<PayrollJournalDtos.CentreView>> centres() {
        return ResponseEntity.ok(ApiResponse.success(journals.centreAccounts(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping("/cost-centres/{costCentreId}")
    @PreAuthorize("T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canConfigure(authentication)")
    @Operation(summary = "Give a cost centre its own salaries and employer cost accounts (both blank removes them), with a reason")
    public ResponseEntity<ApiResponse<PayrollJournalDtos.CentreView>> saveCentre(@PathVariable UUID costCentreId, @RequestBody PayrollJournalDtos.SetCentreAccounts req, Principal principal) {
        return ResponseEntity.ok(ApiResponse.success("Saved", journals.saveCentreAccounts(TenantContext.getTenantIdAsObject(), costCentreId, req, user(principal))));
    }

    @GetMapping("/pay-runs/{payRunId}")
    @PreAuthorize("T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canRead(authentication)")
    @Operation(summary = "The journal a pay run would post, or the one already posted, or why it cannot be posted")
    public ResponseEntity<ApiResponse<PayrollJournalDtos.Preview>> preview(@PathVariable UUID payRunId) {
        return ResponseEntity.ok(ApiResponse.success(journals.preview(TenantContext.getTenantIdAsObject(), payRunId)));
    }

    @PostMapping("/pay-runs/{payRunId}/post")
    @PreAuthorize("T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canFinalise(authentication)")
    @Operation(summary = "Post a finalised pay run to Accounting, once")
    public ResponseEntity<ApiResponse<PayrollJournalDtos.Preview>> post(@PathVariable UUID payRunId, Principal principal) {
        return ResponseEntity.ok(ApiResponse.success("Posted to Accounting", journals.post(TenantContext.getTenantIdAsObject(), payRunId, user(principal))));
    }

    private static UUID user(Principal principal) {
        if (principal == null) return null;
        try { return UUID.fromString(principal.getName()); } catch (Exception e) { return null; }
    }
}
