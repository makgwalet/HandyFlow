package za.co.handyflow.platform.bookingagency.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.bookingagency.application.internal.AccessLogService;
import za.co.handyflow.platform.bookingagency.application.internal.BookingAgencyPrivacyService;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** POPIA tools for each client's customer data. Administrators only: they show and remove personal information. */
@RestController
@RequestMapping("/api/v1/booking-agency/clients/{clientId}/privacy")
@RequiredArgsConstructor
@Tag(name = "Booking Agency - Privacy", description = "POPIA operator tools: agreement, access log, export, removal")
public class BookingAgencyPrivacyController {

    public record AgreementRequest(LocalDate signedOn, @Size(max = 200) String reference) {}
    public record RemoveRequest(@NotBlank String clientName) {}
    public record RemovedResponse(int bookingsCleared) {}

    private final BookingAgencyPrivacyService privacy;
    private final AccessLogService accessLog;
    private final FeatureGuard featureGuard;

    @GetMapping
    @PreAuthorize("hasAuthority('BOOKINGAGENCY_ADMIN')")
    @Operation(summary = "Operator agreement, last export and removal for a client")
    public ResponseEntity<ApiResponse<BookingAgencyPrivacyService.Privacy>> get(@PathVariable UUID clientId) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success(privacy.get(TenantContext.getTenantIdAsObject(), clientId)));
    }

    @PutMapping("/agreement")
    @PreAuthorize("hasAuthority('BOOKINGAGENCY_ADMIN')")
    @Operation(summary = "Record the signed operator agreement")
    public ResponseEntity<ApiResponse<BookingAgencyPrivacyService.Privacy>> agreement(@PathVariable UUID clientId, @Valid @RequestBody AgreementRequest req) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success("Saved", privacy.setAgreement(TenantContext.getTenantIdAsObject(), clientId, req.signedOn(), req.reference())));
    }

    @GetMapping("/access-log")
    @PreAuthorize("hasAuthority('BOOKINGAGENCY_ADMIN')")
    @Operation(summary = "Who looked at or changed this client's customer details")
    public ResponseEntity<ApiResponse<List<AccessLogService.Entry>>> log(@PathVariable UUID clientId,
                                                                          @RequestParam(defaultValue = "50") int limit, @RequestParam(defaultValue = "0") int offset) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success(accessLog.recent(TenantContext.getTenantIdAsObject(), clientId, limit, offset)));
    }

    @GetMapping("/export")
    @PreAuthorize("hasAuthority('BOOKINGAGENCY_ADMIN')")
    @Operation(summary = "Everything held about this client's customers, as a file")
    public ResponseEntity<Map<String, Object>> export(@PathVariable UUID clientId) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=\"customer-data.json\"")
                .header("Cache-Control", "no-store")
                .body(privacy.export(TenantContext.getTenantIdAsObject(), clientId));
    }

    @PostMapping("/remove-customer-data")
    @PreAuthorize("hasAuthority('BOOKINGAGENCY_ADMIN')")
    @Operation(summary = "Remove customer names, phones, emails and notes from a client that has left")
    public ResponseEntity<ApiResponse<RemovedResponse>> remove(@PathVariable UUID clientId, @Valid @RequestBody RemoveRequest req) {
        featureGuard.requireModule("bookingagency");
        int n = privacy.removeCustomerData(TenantContext.getTenantIdAsObject(), clientId, req.clientName());
        return ResponseEntity.ok(ApiResponse.success("Customer details removed", new RemovedResponse(n)));
    }
}
