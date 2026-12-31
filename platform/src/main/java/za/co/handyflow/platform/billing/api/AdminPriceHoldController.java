package za.co.handyflow.platform.billing.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.invoicing.InvoiceEngine.Actor;
import za.co.handyflow.platform.billing.invoicing.PriceHolds;
import za.co.handyflow.platform.shared.ApiResponse;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** For HandyFlow staff: which companies keep an old module price, and ending that with a written notice. Raising what a customer pays needs the right to approve prices. */
@RestController
@RequestMapping("/api/v1/admin/billing/price-holds")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('ADMIN_PRICING_APPROVE')")
@Tag(name = "Admin price holds", description = "Companies that keep an old module price")
public class AdminPriceHoldController {

    /** @param newPrice the price shown on the screen, as a check */
    public record EndRequest(@NotNull LocalDate from, @NotNull BigDecimal newPrice) {}

    private final PriceHolds holds;

    @GetMapping
    @PreAuthorize("hasAuthority('ADMIN_BILLING_READ')")
    @Operation(summary = "Companies that keep an old price, by module, with what they were told")
    public ResponseEntity<ApiResponse<List<PriceHolds.ModuleHolds>>> list() { return ResponseEntity.ok(ApiResponse.success(holds.list())); }

    @GetMapping("/{moduleKey}/notice")
    @Operation(summary = "The notice as the first company would get it. Sends nothing")
    public ResponseEntity<ApiResponse<PriceHolds.Notice>> notice(@PathVariable String moduleKey, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from) {
        return ResponseEntity.ok(ApiResponse.success(holds.preview(moduleKey, from)));
    }

    @PostMapping("/{moduleKey}/end")
    @Operation(summary = "Send the notice to every company that keeps an old price of this module, and end it on that day")
    public ResponseEntity<ApiResponse<PriceHolds.Outcome>> end(@PathVariable String moduleKey, @Valid @RequestBody EndRequest r) {
        return ResponseEntity.ok(ApiResponse.success(holds.end(moduleKey, r.from(), r.newPrice(), me())));
    }

    @PostMapping("/{moduleKey}/withdraw")
    @Operation(summary = "Take an announced price change back and tell the companies")
    public ResponseEntity<ApiResponse<PriceHolds.Outcome>> withdraw(@PathVariable String moduleKey) { return ResponseEntity.ok(ApiResponse.success(holds.withdraw(moduleKey, me()))); }

    private UUID getAdminId() {
        var auth = org.springframework.security.core.context.SecurityContextHolder
                .getContext().getAuthentication();
        return UUID.fromString(auth.getPrincipal().toString());
    }

    @SuppressWarnings("unchecked")
    private String getAdminEmail() {
        var auth = org.springframework.security.core.context.SecurityContextHolder
                .getContext().getAuthentication();
        if (auth != null && auth.getDetails() instanceof java.util.Map) {
            var details = (java.util.Map<String, String>) auth.getDetails();
            String email = details.get("email");
            if (email != null && !email.isBlank()) return email;
        }
        return "unknown-admin";
    }

    private Actor me() { return new Actor(getAdminId(), getAdminEmail()); }
}
