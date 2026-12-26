package za.co.handyflow.platform.billing.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.invoicing.CardCollection;
import za.co.handyflow.platform.payments.Payments;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.UUID;

/** A company paying HandyFlow by card. The company comes from the token; card details are only ever typed on the provider's page. */
@RestController
@RequestMapping("/api/v1/billing/card")
@RequiredArgsConstructor
@Tag(name = "Billing", description = "Subscription and plan management")
public class CardController {

    /** @param available false until HandyFlow has switched card payments on @param method null without a saved card */
    public record CardView(boolean available, Payments.Method method) {}

    /** @param invoiceId empty = only save a card @param consent the person agrees that this card is charged for later HandyFlow invoices */
    public record SessionRequest(UUID invoiceId, boolean consent) {}

    public record PaymentView(String reference, String status, String failure, String actionUrl) {}

    private final Payments payments;
    private final CardCollection collection;

    @GetMapping
    @PreAuthorize("hasAuthority('BILLING_READ')")
    @Operation(summary = "The saved card: brand and last four digits")
    public ResponseEntity<ApiResponse<CardView>> card() { return ResponseEntity.ok(ApiResponse.success(new CardView(payments.available(), payments.method(tenant())))); }

    @PostMapping("/session")
    @PreAuthorize("hasAuthority('BILLING_MANAGE')")
    @Operation(summary = "Start paying an invoice, or saving a card, on the provider's own page")
    public ResponseEntity<ApiResponse<Payments.Session>> session(@Valid @RequestBody SessionRequest req) {
        return ResponseEntity.ok(ApiResponse.success(collection.session(tenant(), req.invoiceId(), req.consent(), TenantContext.getCurrentUserId())));
    }

    @PostMapping("/payments/{reference}/check")
    @PreAuthorize("hasAuthority('BILLING_READ')")
    @Operation(summary = "After coming back from the provider: asks the provider what happened. What the browser says is not used")
    public ResponseEntity<ApiResponse<PaymentView>> check(@PathVariable String reference) {
        Payments.Payment p = payments.check(tenant(), reference);
        return ResponseEntity.ok(ApiResponse.success(new PaymentView(p.reference(), p.status(), p.failure(), p.actionUrl())));
    }

    @DeleteMapping("/{methodId}")
    @PreAuthorize("hasAuthority('BILLING_MANAGE')")
    @Operation(summary = "Remove the saved card")
    public ResponseEntity<ApiResponse<Void>> remove(@PathVariable UUID methodId) {
        payments.removeMethod(tenant(), methodId, TenantContext.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.success("Card removed", null));
    }

    private static UUID tenant() { return TenantContext.getTenantIdAsObject().getValue(); }
}
