package za.co.handyflow.platform.auditpractice.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.auditpractice.application.internal.EngagementWorkService;
import za.co.handyflow.platform.auditpractice.application.internal.EngagementWorkService.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** Engagement letters, time and budget. */
@RestController
@RequestMapping("/api/v1/audit-practice/engagements/{id}")
@RequiredArgsConstructor
@Tag(name = "Audit Practice - Letters and time")
public class EngagementWorkController {

    public record LetterBody(String body) {}
    public record BudgetBody(BigDecimal budgetHours, BigDecimal budgetFee) {}

    private static final String READ = "hasAnyAuthority('AUDITPRACTICE_READ','AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";
    private static final String MANAGE = "hasAnyAuthority('AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";

    private final EngagementWorkService service;
    private final FeatureGuard featureGuard;

    private TenantId tenant() {
        featureGuard.requireModule("externalaudit");
        return TenantContext.getTenantIdAsObject();
    }

    private static <T> ResponseEntity<ApiResponse<T>> ok(T body) { return ResponseEntity.ok(ApiResponse.success(body)); }

    @GetMapping("/letters") @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<Letter>>> letters(@PathVariable UUID id) { return ok(service.letters(tenant(), id)); }

    @PostMapping("/letters") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<List<Letter>>> newLetter(@PathVariable UUID id, @RequestBody LetterBody b) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Letter drafted", service.newLetter(tenant(), id, b.body(), TenantContext.getCurrentUserId())));
    }

    @PutMapping("/letters/{letterId}") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<List<Letter>>> edit(@PathVariable UUID id, @PathVariable UUID letterId, @RequestBody LetterBody b) { return ok(service.editDraft(tenant(), id, letterId, b.body())); }

    @DeleteMapping("/letters/{letterId}") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<List<Letter>>> remove(@PathVariable UUID id, @PathVariable UUID letterId) { return ok(service.removeDraft(tenant(), id, letterId)); }

    @PostMapping("/letters/{letterId}/issue") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<List<Letter>>> issue(@PathVariable UUID id, @PathVariable UUID letterId) { return ok(service.issue(tenant(), id, letterId, TenantContext.getCurrentUserId())); }

    @PostMapping("/letters/{letterId}/signed") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<List<Letter>>> signed(@PathVariable UUID id, @PathVariable UUID letterId, @RequestBody SignBody b) { return ok(service.recordSigned(tenant(), id, letterId, b)); }

    @GetMapping("/time") @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<TimeSummary>> time(@PathVariable UUID id) { return ok(service.summary(tenant(), id)); }

    @PutMapping("/budget") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<TimeSummary>> budget(@PathVariable UUID id, @RequestBody BudgetBody b) { return ok(service.setBudget(tenant(), id, b.budgetHours(), b.budgetFee(), TenantContext.getCurrentUserId())); }

    /** Anyone on the team logs their own time, so reading is enough. */
    @PostMapping("/time") @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<TimeSummary>> log(@PathVariable UUID id, @RequestBody NewTime n) { return ok(service.logTime(tenant(), id, n, TenantContext.getCurrentUserId())); }

    @DeleteMapping("/time/{entryId}") @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<TimeSummary>> removeTime(@PathVariable UUID id, @PathVariable UUID entryId) { return ok(service.removeTime(tenant(), id, entryId, TenantContext.getCurrentUserId())); }
}
