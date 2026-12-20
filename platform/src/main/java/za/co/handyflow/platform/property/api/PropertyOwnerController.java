package za.co.handyflow.platform.property.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.property.application.internal.PropertyDocumentService;
import za.co.handyflow.platform.property.application.internal.PropertyOwnerService;
import za.co.handyflow.platform.property.application.internal.PropertyOwnerService.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Property owners, costs paid for them, owner statements and the trust summary (PR-11). Reads need PROPERTY_READ, changes PROPERTY_FINANCE. */
@RestController
@RequestMapping("/api/v1/property/owners")
@RequiredArgsConstructor
@Tag(name = "Property owners", description = "Owners, owner statements, trust summary")
public class PropertyOwnerController {

    public record AssignRequest(UUID ownerId) {}
    public record PrepareRequest(UUID ownerId, int year, int month) {}
    public record PaidRequest(LocalDate paidOn, String reference, UUID bankAccountId) {}

    private final PropertyOwnerService service;
    private final PropertyDocumentService documents;
    private final FeatureGuard featureGuard;

    private TenantId tenant() { return TenantContext.getTenantIdAsObject(); }
    private UUID user() { try { return TenantContext.getCurrentUserId(); } catch (RuntimeException e) { return null; } }

    @GetMapping
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    @Operation(summary = "Owners, with the number of properties each has")
    public ResponseEntity<ApiResponse<List<Owner>>> owners() {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.owners(tenant())));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('PROPERTY_FINANCE')")
    public ResponseEntity<ApiResponse<Map<String, UUID>>> add(@RequestBody OwnerRequest r) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(Map.of("id", service.addOwner(tenant(), r))));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('PROPERTY_FINANCE')")
    public ResponseEntity<ApiResponse<Void>> update(@PathVariable UUID id, @RequestBody OwnerRequest r) {
        featureGuard.requireModule("property");
        service.updateOwner(tenant(), id, r);
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    @GetMapping("/properties")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<List<PropertyOwnerRow>>> propertyOwners() {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.propertyOwners(tenant())));
    }

    @PutMapping("/properties/{propertyId}")
    @PreAuthorize("hasAuthority('PROPERTY_FINANCE')")
    @Operation(summary = "Say which owner a property belongs to (empty to clear)")
    public ResponseEntity<ApiResponse<Void>> assign(@PathVariable UUID propertyId, @RequestBody AssignRequest r) {
        featureGuard.requireModule("property");
        service.assignProperty(tenant(), propertyId, r.ownerId());
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    @GetMapping("/expenses")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<List<Expense>>> expenses(@RequestParam(required = false) UUID ownerId, @RequestParam(defaultValue = "false") boolean openOnly) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.expenses(tenant(), ownerId, openOnly)));
    }

    @PostMapping("/expenses")
    @PreAuthorize("hasAuthority('PROPERTY_FINANCE')")
    public ResponseEntity<ApiResponse<Map<String, UUID>>> addExpense(@RequestBody ExpenseRequest r) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(Map.of("id", service.addExpense(tenant(), r, user()))));
    }

    @DeleteMapping("/expenses/{id}")
    @PreAuthorize("hasAuthority('PROPERTY_FINANCE')")
    public ResponseEntity<ApiResponse<Void>> deleteExpense(@PathVariable UUID id) {
        featureGuard.requireModule("property");
        service.deleteExpense(tenant(), id);
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    @GetMapping("/statements")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<List<StatementRow>>> statements(@RequestParam(required = false) UUID ownerId) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.statements(tenant(), ownerId, null)));
    }

    @PostMapping("/statements/prepare")
    @PreAuthorize("hasAuthority('PROPERTY_FINANCE')")
    @Operation(summary = "Work out the draft statement for an owner and month (can be redone until it is issued)")
    public ResponseEntity<ApiResponse<Map<String, UUID>>> prepare(@RequestBody PrepareRequest r) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(Map.of("id", service.prepare(tenant(), r.ownerId(), r.year(), r.month()))));
    }

    @PostMapping("/statements/{id}/issue")
    @PreAuthorize("hasAuthority('PROPERTY_FINANCE')")
    public ResponseEntity<ApiResponse<StatementRow>> issue(@PathVariable UUID id) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.issue(tenant(), id, user())));
    }

    @PostMapping("/statements/{id}/paid")
    @PreAuthorize("hasAuthority('PROPERTY_FINANCE')")
    public ResponseEntity<ApiResponse<Void>> paid(@PathVariable UUID id, @RequestBody PaidRequest r) {
        featureGuard.requireModule("property");
        service.markPaid(tenant(), id, r.paidOn(), r.reference(), r.bankAccountId());
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    @GetMapping(value = "/statements/{id}/pdf", produces = "application/pdf")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<byte[]> pdf(@PathVariable UUID id) {
        featureGuard.requireModule("property");
        byte[] bytes = documents.ownerStatementPdf(tenant(), id);
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"Owner statement.pdf\"")
                .contentType(org.springframework.http.MediaType.APPLICATION_PDF).body(bytes);
    }

    @GetMapping("/trust")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    @Operation(summary = "What the agency must hold in trust for each owner")
    public ResponseEntity<ApiResponse<List<TrustRow>>> trust() {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.trust(tenant(), LocalDate.now(ZoneId.of("Africa/Johannesburg")))));
    }
}
