package za.co.handyflow.platform.auditpractice.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.auditpractice.application.internal.SampleService;
import za.co.handyflow.platform.auditpractice.application.internal.SampleService.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/** Judgmental samples of an engagement. */
@RestController
@RequestMapping("/api/v1/audit-practice/engagements/{id}/samples")
@RequiredArgsConstructor
@Tag(name = "Audit Practice - Samples")
public class SampleController {

    public record ItemsBody(String text) {}
    public record ConclusionBody(String conclusion) {}

    private static final String READ = "hasAnyAuthority('AUDITPRACTICE_READ','AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";
    private static final String MANAGE = "hasAnyAuthority('AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";

    private final SampleService service;
    private final FeatureGuard featureGuard;

    private TenantId tenant() {
        featureGuard.requireModule("externalaudit");
        return TenantContext.getTenantIdAsObject();
    }

    private static <T> ResponseEntity<ApiResponse<T>> ok(T body) { return ResponseEntity.ok(ApiResponse.success(body)); }

    @GetMapping @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<Row>>> list(@PathVariable UUID id) { return ok(service.list(tenant(), id)); }

    @GetMapping("/{sid}") @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<Detail>> detail(@PathVariable UUID id, @PathVariable UUID sid) { return ok(service.detail(tenant(), id, sid)); }

    @PostMapping @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Detail>> create(@PathVariable UUID id, @RequestBody Body b) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Sample started", service.create(tenant(), id, b, TenantContext.getCurrentUserId())));
    }

    @PostMapping("/select") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Detail>> select(@PathVariable UUID id, @RequestBody SelectBody b) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Sample selected", service.select(tenant(), id, b, TenantContext.getCurrentUserId())));
    }

    @PutMapping("/{sid}") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Detail>> edit(@PathVariable UUID id, @PathVariable UUID sid, @RequestBody Body b) { return ok(service.edit(tenant(), id, sid, b)); }

    @PostMapping("/{sid}/items") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<ImportResult>> addItems(@PathVariable UUID id, @PathVariable UUID sid, @RequestBody ItemsBody b) { return ok(service.addItems(tenant(), id, sid, b.text())); }

    @DeleteMapping("/{sid}/items/{itemId}") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Detail>> removeItem(@PathVariable UUID id, @PathVariable UUID sid, @PathVariable UUID itemId) { return ok(service.removeItem(tenant(), id, sid, itemId)); }

    @PostMapping("/{sid}/items/{itemId}/result") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Detail>> test(@PathVariable UUID id, @PathVariable UUID sid, @PathVariable UUID itemId, @RequestBody ResultBody b) {
        return ok(service.test(tenant(), id, sid, itemId, b, TenantContext.getCurrentUserId()));
    }

    @PostMapping("/{sid}/complete") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Detail>> complete(@PathVariable UUID id, @PathVariable UUID sid, @RequestBody ConclusionBody b) { return ok(service.complete(tenant(), id, sid, b.conclusion(), TenantContext.getCurrentUserId())); }
}
