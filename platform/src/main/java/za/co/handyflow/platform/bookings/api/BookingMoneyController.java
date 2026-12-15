package za.co.handyflow.platform.bookings.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.bookings.application.internal.BookingInvoiceService;
import za.co.handyflow.platform.bookings.dto.MoneyDtos.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.UUID;

/** Booking money: raise a draft invoice from a booking, link a booking to a customer, and the VAT-inclusive-prices setting. */
@RestController
@RequestMapping("/api/v1/bookings")
@RequiredArgsConstructor
@Tag(name = "Bookings - Money")
public class BookingMoneyController {

    private final BookingInvoiceService service;
    private final FeatureGuard featureGuard;

    @PostMapping("/{id}/invoice")
    @PreAuthorize("hasAnyAuthority('BOOKINGS_BOOK','BOOKINGS_MANAGE','BOOKINGS_ADMIN') and hasAuthority('INVOICE_CREATE')")
    @Operation(summary = "Raise a DRAFT invoice from a completed booking (or from a no-show, for a no-show fee). It is never issued here")
    public ResponseEntity<ApiResponse<InvoiceResponse>> invoice(@PathVariable UUID id, @Valid @RequestBody(required = false) InvoiceRequest request) {
        featureGuard.requireModule("bookings");
        return ResponseEntity.status(201).body(ApiResponse.success("Draft invoice created",
                service.invoice(TenantContext.getTenantIdAsObject(), id, request == null ? null : request.noShowFee())));
    }

    @PutMapping("/{id}/customer")
    @PreAuthorize("hasAnyAuthority('BOOKINGS_BOOK','BOOKINGS_MANAGE','BOOKINGS_ADMIN')")
    @Operation(summary = "Link a booking to a customer record")
    public ResponseEntity<ApiResponse<Void>> linkCustomer(@PathVariable UUID id, @Valid @RequestBody LinkCustomerRequest request) {
        featureGuard.requireModule("bookings");
        service.linkCustomer(TenantContext.getTenantIdAsObject(), id, request.customerId());
        return ResponseEntity.ok(ApiResponse.success("Customer linked", null));
    }

    @GetMapping("/money-settings")
    @PreAuthorize("hasAnyAuthority('BOOKINGS_READ','BOOKINGS_SETUP','BOOKINGS_MANAGE','BOOKINGS_ADMIN')")
    @Operation(summary = "Do service prices include VAT?")
    public ResponseEntity<ApiResponse<MoneySettings>> settings() {
        featureGuard.requireModule("bookings");
        return ResponseEntity.ok(ApiResponse.success(service.settings(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping("/money-settings")
    @PreAuthorize("hasAnyAuthority('BOOKINGS_SETUP','BOOKINGS_MANAGE','BOOKINGS_ADMIN')")
    @Operation(summary = "Say whether service prices include VAT")
    public ResponseEntity<ApiResponse<MoneySettings>> saveSettings(@Valid @RequestBody MoneySettings request) {
        featureGuard.requireModule("bookings");
        return ResponseEntity.ok(ApiResponse.success(service.saveSettings(TenantContext.getTenantIdAsObject(), request)));
    }
}
