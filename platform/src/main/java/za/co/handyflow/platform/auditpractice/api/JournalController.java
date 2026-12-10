package za.co.handyflow.platform.auditpractice.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.auditpractice.application.internal.JournalRules.Criteria;
import za.co.handyflow.platform.auditpractice.application.internal.JournalAnalysis;
import za.co.handyflow.platform.auditpractice.application.internal.JournalService;
import za.co.handyflow.platform.auditpractice.application.internal.JournalService.*;
import za.co.handyflow.platform.auditpractice.application.internal.SampleService;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/** Journal listings and journal entry testing of an engagement. */
@RestController
@RequestMapping("/api/v1/audit-practice/engagements/{id}/journals")
@RequiredArgsConstructor
@Tag(name = "Audit Practice - Journals")
public class JournalController {

    private static final String READ = "hasAnyAuthority('AUDITPRACTICE_READ','AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";
    private static final String MANAGE = "hasAnyAuthority('AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";

    private final JournalService service;
    private final FeatureGuard featureGuard;

    private TenantId tenant() {
        featureGuard.requireModule("auditpractice");
        return TenantContext.getTenantIdAsObject();
    }

    private static <T> ResponseEntity<ApiResponse<T>> ok(T body) { return ResponseEntity.ok(ApiResponse.success(body)); }

    @GetMapping @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<Summary>>> list(@PathVariable UUID id) { return ok(service.list(tenant(), id)); }

    @PostMapping @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Summary>> importListing(@PathVariable UUID id, @RequestBody ImportBody b) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Journal listing saved", service.importListing(tenant(), id, b, TenantContext.getCurrentUserId())));
    }

    /** Runs the criteria over a listing. It changes nothing, so reading is enough. */
    @PostMapping("/{jid}/run") @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<RunResult>> run(@PathVariable UUID id, @PathVariable UUID jid, @RequestBody Criteria c) { return ok(service.run(tenant(), id, jid, c)); }

    /** Whole-listing analysis. Changes nothing. */
    @GetMapping("/{jid}/analysis") @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<JournalAnalysis.Result>> analysis(@PathVariable UUID id, @PathVariable UUID jid, @RequestParam(required = false) Integer windowDays) {
        return ok(service.analyse(tenant(), id, jid, windowDays));
    }

    @PostMapping("/{jid}/to-sample") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<SampleService.Detail>> toSample(@PathVariable UUID id, @PathVariable UUID jid, @RequestBody SampleBody b) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Sample made from the journal entries", service.toSample(tenant(), id, jid, b, TenantContext.getCurrentUserId())));
    }
}
