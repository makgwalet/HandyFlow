package za.co.handyflow.platform.crm.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.crm.application.internal.Customer360Service;
import za.co.handyflow.platform.crm.application.internal.CustomerBulkService;
import za.co.handyflow.platform.crm.application.internal.CustomerDuplicateService;
import za.co.handyflow.platform.crm.application.internal.CustomerService;
import za.co.handyflow.platform.crm.domain.repository.Customer360Repository.Customer360Summary;
import za.co.handyflow.platform.crm.dto.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.UUID;

/**
 * CustomerController — REST API for CRM customer management.
 *
 * ═══════════════════════════════════════════════════════════════════════
 * WHY keep controllers thin?
 *
 * A controller should do exactly four things:
 *   1. Parse/validate the HTTP request
 *   2. Call the service
 *   3. Map the result to an HTTP response
 *   4. Handle HTTP-level concerns (status codes, headers)
 *
 * Business logic (uniqueness checks, state transitions, audit logging)
 * belongs in CustomerService and the Customer domain entity.
 * If you find yourself writing an if/else in a controller, ask yourself:
 * "should this be in the service instead?"
 *
 * WHY move featureGuard to a single class-level point?
 * Calling featureGuard.requireModule("crm") in every method is noise.
 * Use AOP or a HandlerInterceptor to apply it once per controller class.
 * We keep it here in init() via a @ModelAttribute pre-check pattern —
 * but the cleanest solution is a custom @FeatureModule("crm") annotation
 * on the class processed by an aspect.  Either way, it's one line, not five.
 * ═══════════════════════════════════════════════════════════════════════
 */
@RestController
@RequestMapping("/api/v1/crm/customers")
@RequiredArgsConstructor
@Tag(name = "CRM - Customers", description = "Customer relationship management")
public class CustomerController {

    private final CustomerService   customerService;
    private final Customer360Service customer360Service;
    private final CustomerDuplicateService duplicateService;
    private final CustomerBulkService bulkService;
    private final FeatureGuard      featureGuard;

    /**
     * WHY @ModelAttribute?
     * This method runs before EVERY handler in this controller.
     * It's the right place for cross-cutting pre-conditions like
     * feature flag checks.  If the module isn't enabled, it throws
     * before any business logic runs.
     */
    @ModelAttribute
    public void requireCrmModule() {
        featureGuard.requireModule("crm");
    }

    // ══════════════════════════════════════════════════════════════════════
    // LIST & READ
    // ══════════════════════════════════════════════════════════════════════

    @GetMapping
    @PreAuthorize("hasAuthority('CUSTOMER_READ')")
    @Operation(summary = "List active customers with optional search, pagination, and ownership filter")
    public ResponseEntity<ApiResponse<Page<CustomerResponse>>> getCustomers(
            @Parameter(description = "Full-text search across name, email, phone, VAT number")
            @RequestParam(required = false) String search,
            @Parameter(description = "If true, only customers owned by the current user, or unowned — the \"my leads\" filter")
            @RequestParam(required = false) Boolean mine,
            @RequestParam(required = false) za.co.handyflow.platform.crm.domain.model.CustomerType type,
            @RequestParam(required = false) za.co.handyflow.platform.crm.domain.model.CustomerStatus status,
            @RequestParam(required = false) UUID ownerId,
            @RequestParam(required = false) Boolean unowned,
            @RequestParam(required = false) za.co.handyflow.platform.crm.domain.model.LeadSource source,
            @RequestParam(required = false) String tag,
            @PageableDefault(size = 10, sort = "name") Pageable pageable
    ) {
        var tenantId  = TenantContext.getTenantIdAsObject();
        var filter = new za.co.handyflow.platform.crm.application.internal.CustomerFilter(type, status, ownerId, Boolean.TRUE.equals(unowned), source, tag);
        var customers = customerService.getCustomers(tenantId, search, mine, filter, pageable);
        return ResponseEntity.ok(ApiResponse.success(customers));
    }

    @PostMapping("/bulk")
    @PreAuthorize("hasAuthority('CUSTOMER_UPDATE')")
    @Operation(summary = "Add or remove a tag, or set the owner, on up to 200 customers; says which ones could not be changed")
    public ResponseEntity<ApiResponse<BulkCustomerResponse>> bulk(@RequestBody BulkCustomerRequest request) {
        return ResponseEntity.ok(ApiResponse.success(bulkService.run(TenantContext.getTenantIdAsObject(), request)));
    }

    @GetMapping("/matching-ids")
    @PreAuthorize("hasAuthority('CUSTOMER_READ')")
    @Operation(summary = "The ids of everything the list shows for this search and filters (at most 2000), for select-all-matching")
    public ResponseEntity<ApiResponse<MatchingIdsResponse>> matchingIds(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Boolean mine,
            @RequestParam(required = false) za.co.handyflow.platform.crm.domain.model.CustomerType type,
            @RequestParam(required = false) za.co.handyflow.platform.crm.domain.model.CustomerStatus status,
            @RequestParam(required = false) UUID ownerId,
            @RequestParam(required = false) Boolean unowned,
            @RequestParam(required = false) za.co.handyflow.platform.crm.domain.model.LeadSource source,
            @RequestParam(required = false) String tag) {
        var filter = new za.co.handyflow.platform.crm.application.internal.CustomerFilter(type, status, ownerId, Boolean.TRUE.equals(unowned), source, tag);
        return ResponseEntity.ok(ApiResponse.success(customerService.matchingIds(TenantContext.getTenantIdAsObject(), search, mine, filter)));
    }

    public record BulkDeleteRequest(java.util.List<UUID> ids) {}

    @PostMapping("/bulk/delete")
    @PreAuthorize("hasAuthority('CUSTOMER_DELETE')")
    @Operation(summary = "Delete up to 200 customers (restorable); says which ones were refused and why")
    public ResponseEntity<ApiResponse<BulkCustomerResponse>> bulkDelete(@RequestBody BulkDeleteRequest request) {
        return ResponseEntity.ok(ApiResponse.success(bulkService.delete(TenantContext.getTenantIdAsObject(), request.ids())));
    }

    @GetMapping("/tags")
    @PreAuthorize("hasAuthority('CUSTOMER_READ')")
    @Operation(summary = "The tags this account uses, with how many customers carry each (most used first, at most 200)")
    public ResponseEntity<ApiResponse<java.util.List<java.util.Map<String, Object>>>> tags() {
        return ResponseEntity.ok(ApiResponse.success(customerService.tagUsage(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/duplicates")
    @PreAuthorize("hasAuthority('CUSTOMER_READ')")
    @Operation(summary = "Groups of customers that look like the same business entered more than once")
    public ResponseEntity<ApiResponse<DuplicatesResponse>> findDuplicates() {
        return ResponseEntity.ok(ApiResponse.success(duplicateService.find(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/duplicates/dismiss")
    @PreAuthorize("hasAuthority('CUSTOMER_UPDATE')")
    @Operation(summary = "Mark these customers as not duplicates of each other")
    public ResponseEntity<ApiResponse<Integer>> dismissDuplicates(@Valid @RequestBody DismissDuplicatesRequest request) {
        return ResponseEntity.ok(ApiResponse.success(duplicateService.dismiss(TenantContext.getTenantIdAsObject(), request.customerIds())));
    }

    @GetMapping("/pipeline")
    @PreAuthorize("hasAuthority('CUSTOMER_READ')")
    @Operation(summary = "Active leads with their pipeline stage, deal value and owner (pipeline board)")
    public ResponseEntity<ApiResponse<java.util.List<CustomerResponse>>> getPipeline() {
        return ResponseEntity.ok(ApiResponse.success(customerService.getPipeline(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('CUSTOMER_READ')")
    @Operation(summary = "Get a single active customer by ID")
    public ResponseEntity<ApiResponse<CustomerResponse>> getCustomer(@PathVariable UUID id) {
        var tenantId = TenantContext.getTenantIdAsObject();
        var customer = customerService.getCustomer(tenantId, id);
        return ResponseEntity.ok(ApiResponse.success(customer));
    }

    /**
     * WHY? Staff make mistakes.  Showing deleted customers allows
     * them to restore accidentally deleted records without a developer
     * having to run a SQL query.
     */
    @GetMapping("/deleted")
    @PreAuthorize("hasAuthority('CUSTOMER_DELETE')")  // reuse delete authority for restore too
    @Operation(summary = "List soft-deleted customers (restorable)")
    public ResponseEntity<ApiResponse<Page<CustomerResponse>>> getDeletedCustomers(
            @PageableDefault(size = 10, sort = "name") Pageable pageable
    ) {
        var tenantId  = TenantContext.getTenantIdAsObject();
        var customers = customerService.getDeletedCustomers(tenantId, pageable);
        return ResponseEntity.ok(ApiResponse.success(customers));
    }

    // ══════════════════════════════════════════════════════════════════════
    // CREATE & UPDATE
    // ══════════════════════════════════════════════════════════════════════

    @PostMapping
    @PreAuthorize("hasAuthority('CUSTOMER_CREATE')")
    @Operation(summary = "Create a new customer or lead")
    public ResponseEntity<ApiResponse<CustomerResponse>> createCustomer(
            @Valid @RequestBody CreateCustomerRequest request,
            @Parameter(description = "True after the person has seen the similar-name warning and chose Create anyway")
            @RequestParam(defaultValue = "false") boolean confirmDuplicate
    ) {
        var tenantId = TenantContext.getTenantIdAsObject();
        var customer = customerService.createCustomer(tenantId, request, confirmDuplicate);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Customer created", customer));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('CUSTOMER_UPDATE')")
    @Operation(summary = "Update customer details")
    public ResponseEntity<ApiResponse<CustomerResponse>> updateCustomer(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateCustomerRequest request
    ) {
        var tenantId = TenantContext.getTenantIdAsObject();
        var customer = customerService.updateCustomer(tenantId, id, request);
        return ResponseEntity.ok(ApiResponse.success("Customer updated", customer));
    }

    // ══════════════════════════════════════════════════════════════════════
    // DELETE & RESTORE
    // ══════════════════════════════════════════════════════════════════════

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('CUSTOMER_DELETE')")
    @Operation(summary = "Soft-delete a customer (restorable)")
    public ResponseEntity<ApiResponse<Void>> deleteCustomer(@PathVariable UUID id) {
        var tenantId = TenantContext.getTenantIdAsObject();
        customerService.softDeleteCustomer(tenantId, id);
        return ResponseEntity.ok(ApiResponse.success("Customer deleted", null));
    }

    /**
     * WHY POST and not PUT?
     * Restore is an action (a command), not an update to a resource.
     * POST /{id}/restore reads as "perform the restore action on customer {id}".
     * PUT /{id} would require sending the full customer body.
     */
    @PostMapping("/{id}/restore")
    @PreAuthorize("hasAuthority('CUSTOMER_DELETE')")
    @Operation(summary = "Restore a previously soft-deleted customer")
    public ResponseEntity<ApiResponse<CustomerResponse>> restoreCustomer(@PathVariable UUID id) {
        var tenantId = TenantContext.getTenantIdAsObject();
        var customer = customerService.restoreCustomer(tenantId, id);
        return ResponseEntity.ok(ApiResponse.success("Customer restored", customer));
    }

    // ══════════════════════════════════════════════════════════════════════
    // ACTIVITY TIMELINE
    // ══════════════════════════════════════════════════════════════════════

    /**
     * Paginated activity timeline for a customer.
     * Returns: created, updated, deleted, restored, bookings linked, invoices linked, notes.
     * WHY paginated? A customer used for 2 years could have 500+ events.
     */
    @GetMapping("/{id}/activities")
    @PreAuthorize("hasAuthority('CUSTOMER_READ')")
    @Operation(summary = "Get paginated activity timeline for a customer")
    public ResponseEntity<ApiResponse<Page<CustomerActivityResponse>>> getActivities(
            @PathVariable UUID id,
            @PageableDefault(size = 20) Pageable pageable
    ) {
        var tenantId    = TenantContext.getTenantIdAsObject();
        var activities  = customerService.getActivities(tenantId, id, pageable);
        return ResponseEntity.ok(ApiResponse.success(activities));
    }

    /**
     * Add a manual timestamped note to a customer's timeline.
     * Different from the freeform notes field — this records WHO said WHAT and WHEN.
     */
    @PostMapping("/{id}/notes")
    @PreAuthorize("hasAuthority('CUSTOMER_UPDATE')")
    @Operation(summary = "Add a timestamped note to the customer's activity timeline")
    public ResponseEntity<ApiResponse<CustomerActivityResponse>> addNote(
            @PathVariable UUID id,
            @Valid @RequestBody AddNoteRequest request
    ) {
        var tenantId = TenantContext.getTenantIdAsObject();
        var activity = customerService.addNote(tenantId, id, request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Note added", activity));
    }

    // ══════════════════════════════════════════════════════════════════════
    // TAG MANAGEMENT
    // ══════════════════════════════════════════════════════════════════════

    /**
     * WHY PUT not POST? Adding a tag is idempotent — adding "vip" twice
     * results in the same state.  PUT communicates idempotency.
     */
    @PutMapping("/{id}/tags/{tag}")
    @PreAuthorize("hasAuthority('CUSTOMER_UPDATE')")
    @Operation(summary = "Add a tag to a customer")
    public ResponseEntity<ApiResponse<CustomerResponse>> addTag(
            @PathVariable UUID id,
            @PathVariable String tag
    ) {
        var tenantId = TenantContext.getTenantIdAsObject();
        var customer = customerService.addTag(tenantId, id, tag);
        return ResponseEntity.ok(ApiResponse.success(customer));
    }

    @DeleteMapping("/{id}/tags/{tag}")
    @PreAuthorize("hasAuthority('CUSTOMER_UPDATE')")
    @Operation(summary = "Remove a tag from a customer")
    public ResponseEntity<ApiResponse<CustomerResponse>> removeTag(
            @PathVariable UUID id,
            @PathVariable String tag
    ) {
        var tenantId = TenantContext.getTenantIdAsObject();
        var customer = customerService.removeTag(tenantId, id, tag);
        return ResponseEntity.ok(ApiResponse.success(customer));
    }

    // ══════════════════════════════════════════════════════════════════════
    // CUSTOMER 360 VIEW
    // ══════════════════════════════════════════════════════════════════════

    @GetMapping("/{id}/360")
    @PreAuthorize("hasAuthority('CUSTOMER_READ')")
    @Operation(summary = "Customer 360 — linked booking and invoice summary")
    public ResponseEntity<ApiResponse<Customer360Summary>> get360Summary(
            @PathVariable UUID id
    ) {
        var tenantId = TenantContext.getTenantIdAsObject();
        var summary  = customer360Service.get360(tenantId, id);
        return ResponseEntity.ok(ApiResponse.success(summary));
    }

    // ══════════════════════════════════════════════════════════════════════
    // LEAD OWNERSHIP / ASSIGNMENT
    // ══════════════════════════════════════════════════════════════════════

    /** FIX: backlog 4.1 — "no lead ownership/assignment" gap. */
    @PatchMapping("/{id}/owner")
    @PreAuthorize("hasAuthority('CUSTOMER_UPDATE')")
    @Operation(summary = "Reassign (or unassign, with a null ownerId) a customer's owner")
    public ResponseEntity<ApiResponse<CustomerResponse>> assignOwner(
            @PathVariable UUID id,
            @RequestBody UpdateOwnerRequest request
    ) {
        var tenantId = TenantContext.getTenantIdAsObject();
        var customer = customerService.assignOwner(tenantId, id, request.ownerId());
        return ResponseEntity.ok(ApiResponse.success("Owner updated", customer));
    }

    // ══════════════════════════════════════════════════════════════════════
    // DEAL VALUE / EXPECTED CLOSE DATE
    // ══════════════════════════════════════════════════════════════════════

    /**
     * FIX: backlog 4.2 — "no deal value / expected close date" gap. This
     * endpoint was designed and the domain layer (Customer.updateDeal(),
     * CustomerResponse fields) was built, but the endpoint itself was
     * never actually added — confirmed missing on inspection, added now.
     * Same CUSTOMER_UPDATE authority as /owner and /stage above it — no
     * finer-grained authority exists anywhere else in this controller.
     */
    @PatchMapping("/{id}/deal")
    @PreAuthorize("hasAuthority('CUSTOMER_UPDATE')")
    @Operation(summary = "Update a customer's deal value and/or expected close date")
    public ResponseEntity<ApiResponse<CustomerResponse>> updateDeal(
            @PathVariable UUID id,
            @RequestBody UpdateDealRequest request
    ) {
        var tenantId = TenantContext.getTenantIdAsObject();
        var customer = customerService.updateDeal(tenantId, id, request.dealValue(), request.expectedCloseDate());
        return ResponseEntity.ok(ApiResponse.success("Deal info updated", customer));
    }

    // ══════════════════════════════════════════════════════════════════════
    // LEAD PIPELINE STAGE
    // ══════════════════════════════════════════════════════════════════════

    /** FIX: "no lead/pipeline stage tracking" gap. */
    @GetMapping("/{id}/stage")
    @PreAuthorize("hasAuthority('CUSTOMER_READ')")
    @Operation(summary = "Get a lead's current pipeline stage")
    public ResponseEntity<ApiResponse<StageResponse>> getStage(@PathVariable UUID id) {
        var tenantId = TenantContext.getTenantIdAsObject();
        return ResponseEntity.ok(ApiResponse.success(customerService.getStage(tenantId, id)));
    }

    @GetMapping("/{id}/convert-check")
    @PreAuthorize("hasAuthority('CUSTOMER_UPDATE')")
    @Operation(summary = "Which existing customers a lead looks like (same phone, VAT number or name), before it is converted")
    public ResponseEntity<ApiResponse<za.co.handyflow.platform.crm.dto.ConvertCheckResponse>> convertCheck(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(customerService.convertCheck(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/{id}/convert")
    @PreAuthorize("hasAuthority('CUSTOMER_UPDATE')")
    @Operation(summary = "Convert a won lead into a customer (same record). If it looks like an existing customer, a written reason is needed.")
    public ResponseEntity<ApiResponse<CustomerResponse>> convertToCustomer(@PathVariable UUID id,
            @RequestBody(required = false) za.co.handyflow.platform.crm.dto.ConvertRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
                customerService.convertToCustomer(TenantContext.getTenantIdAsObject(), id, request == null ? null : request.overrideReason())));
    }

    @PostMapping("/{id}/undo-convert")
    @PreAuthorize("hasAuthority('CUSTOMER_UPDATE')")
    @Operation(summary = "Undo a conversion: the customer becomes a lead again (refused while it has active bookings or unpaid invoices)")
    public ResponseEntity<ApiResponse<CustomerResponse>> undoConversion(@PathVariable UUID id,
            @RequestBody(required = false) za.co.handyflow.platform.crm.dto.UndoConversionRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
                customerService.undoConversion(TenantContext.getTenantIdAsObject(), id, request == null ? null : request.reason())));
    }

    @PatchMapping("/{id}/stage")
    @PreAuthorize("hasAuthority('CUSTOMER_UPDATE')")
    @Operation(summary = "Change a lead's pipeline stage — only valid for LEAD-type customers")
    public ResponseEntity<ApiResponse<StageResponse>> changeStage(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateStageRequest request
    ) {
        var tenantId = TenantContext.getTenantIdAsObject();
        return ResponseEntity.ok(ApiResponse.success(customerService.changeStage(tenantId, id, request.stage(), request.lostReason(), request.lostNote())));
    }
}