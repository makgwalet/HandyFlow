package za.co.handyflow.platform.paymentevents.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.paymentevents.application.internal.PaymentEventAdminService;
import za.co.handyflow.platform.paymentevents.application.internal.PaymentEventApplyService;
import za.co.handyflow.platform.paymentevents.application.internal.PaymentEventMatchService;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

/**
 * Payment notification endpoints and the received-events queue for a company (patch 1014). Needs PAYMENT_EVENTS_MANAGE (approving needs PAYMENT_EVENTS_APPROVE, from a second person). The token and signing secret
 * are in the response of create and rotate only, once, and those responses are never cached. The public receiving address (PaymentEventPublicController) is off unless switched on.
 */
@RestController
@RequestMapping("/api/v1/platform/payment-events")
@RequiredArgsConstructor
@Tag(name = "Payment events", description = "Endpoints for payment notifications and the queue of events received")
public class PaymentEventController {

    private static final String MANAGE = "hasAuthority('PAYMENT_EVENTS_MANAGE')";
    private static final String APPLY = "hasAuthority('PAYMENT_EVENTS_APPLY')";
    private static final String APPROVE = "hasAuthority('PAYMENT_EVENTS_APPROVE')";

    private final PaymentEventAdminService service;
    private final PaymentEventApplyService applyService;

    public record MappingBody(String statusPath, String amountPath, Boolean amountInCents, String paidValues, String failedValues, String refundValues) {}
    public record CreateBody(String provider, String label, String scheme, String signatureHeader, String timestampHeader, String eventIdPath, String typePath, String referencePath) {}
    public record ResolveBody(String outcome, String note) {}

    private static <T> ResponseEntity<ApiResponse<T>> noStore(String message, T body) {
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(ApiResponse.success(message, body));
    }

    @GetMapping("/endpoints")
    @PreAuthorize(MANAGE)
    @Operation(summary = "This company's endpoints: provider, settings, status, last event, refused calls. Never the token or the secret")
    public ResponseEntity<ApiResponse<List<PaymentEventAdminService.EndpointView>>> endpoints() {
        return noStore("OK", service.endpoints(TenantContext.getTenantIdAsObject()));
    }

    @PostMapping("/endpoints")
    @PreAuthorize(MANAGE)
    @Operation(summary = "Make an endpoint. The callback token and signing secret are returned once")
    public ResponseEntity<ApiResponse<PaymentEventAdminService.Created>> create(@RequestBody CreateBody b) {
        return noStore("Endpoint made. Copy the token and the secret now: they are not shown again. It works once a second person approves it.", service.create(TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId(),
                new PaymentEventAdminService.Settings(b.provider(), b.label(), b.scheme(), b.signatureHeader(), b.timestampHeader(), b.eventIdPath(), b.typePath(), b.referencePath())));
    }

    @PostMapping("/endpoints/{id}/rotate-secret")
    @PreAuthorize(MANAGE)
    @Operation(summary = "Ask for a new signing secret (returned once). It works only when a second person approves it; the old one keeps working until then")
    public ResponseEntity<ApiResponse<PaymentEventAdminService.Created>> rotate(@PathVariable UUID id) {
        return noStore("New secret made. Copy it now: it is not shown again. It works once a second person approves it.", service.rotateSecret(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId()));
    }

    @PostMapping("/endpoints/{id}/approve")
    @PreAuthorize(APPROVE)
    @Operation(summary = "Approve a new endpoint, or a new secret, that someone else asked for. Not the person who asked")
    public ResponseEntity<ApiResponse<PaymentEventAdminService.EndpointView>> approve(@PathVariable UUID id) {
        return noStore("Approved", service.approve(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId()));
    }

    @PostMapping("/endpoints/{id}/revoke")
    @PreAuthorize(MANAGE)
    @Operation(summary = "Stop an endpoint for good. Its token no longer works")
    public ResponseEntity<ApiResponse<PaymentEventAdminService.EndpointView>> revoke(@PathVariable UUID id) {
        return noStore("Revoked", service.revoke(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId()));
    }

    @PutMapping("/endpoints/{id}/mapping")
    @PreAuthorize(MANAGE)
    @Operation(summary = "Where to read the status and amount in this endpoint's notifications, and which status words mean paid, failed or refund. Only feeds a proposal a person reads; applies nothing")
    public ResponseEntity<ApiResponse<PaymentEventAdminService.EndpointView>> mapping(@PathVariable UUID id, @RequestBody MappingBody b) {
        return noStore("Saved", service.setMapping(TenantContext.getTenantIdAsObject(), id,
                new PaymentEventAdminService.Mapping(b.statusPath(), b.amountPath(), Boolean.TRUE.equals(b.amountInCents()), b.paidValues(), b.failedValues(), b.refundValues()), TenantContext.getCurrentUserId()));
    }

    @GetMapping("/events")
    @PreAuthorize(MANAGE)
    @Operation(summary = "Received events, newest first, up to 200. With no state: those that need a person (UNMATCHED, FAILED, CONTRADICTORY). No bodies")
    public ResponseEntity<ApiResponse<List<PaymentEventAdminService.EventRow>>> events(@RequestParam(required = false) String handling, @RequestParam(defaultValue = "100") int limit) {
        return noStore("OK", service.events(TenantContext.getTenantIdAsObject(), handling, limit));
    }

    @GetMapping("/events/{id}")
    @PreAuthorize(MANAGE)
    @Operation(summary = "One event with its redacted body")
    public ResponseEntity<ApiResponse<PaymentEventAdminService.EventDetail>> event(@PathVariable UUID id) {
        return noStore("OK", service.event(TenantContext.getTenantIdAsObject(), id));
    }

    @PostMapping("/events/match")
    @PreAuthorize(MANAGE)
    @Operation(summary = "Match the oldest events still RECEIVED to the module that owns the payment, once. Records who owns each event; pays and posts nothing")
    public ResponseEntity<ApiResponse<PaymentEventMatchService.Summary>> match() {
        return noStore("Matched", service.matchNow(TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId()));
    }

    @PostMapping("/events/{id}/resolve")
    @PreAuthorize(MANAGE)
    @Operation(summary = "Close an event as DONE (handled by hand) or IGNORED, with a note of at least 10 characters. Pays and posts nothing")
    public ResponseEntity<ApiResponse<PaymentEventAdminService.EventRow>> resolve(@PathVariable UUID id, @RequestBody ResolveBody b) {
        return noStore("Closed", service.resolve(TenantContext.getTenantIdAsObject(), id, b.outcome(), b.note(), TenantContext.getCurrentUserId()));
    }

    @PostMapping("/events/{id}/apply")
    @PreAuthorize(APPLY)
    @Operation(summary = "Confirm and apply a matched notification that would mark a waiting payment as paid. Off by default; needs a provider check; never a refund or reversal")
    public ResponseEntity<ApiResponse<PaymentEventApplyService.Applied>> apply(@PathVariable UUID id) {
        return noStore("Applied", applyService.apply(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId()));
    }
}
