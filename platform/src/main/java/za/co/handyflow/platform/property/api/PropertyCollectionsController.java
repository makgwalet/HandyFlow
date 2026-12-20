package za.co.handyflow.platform.property.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.property.application.internal.PropertyCollectionsService;
import za.co.handyflow.platform.property.application.internal.PropertyCollectionsService.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantContext;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Bank statement import, debit orders and screening (PR-9). Money actions need PROPERTY_FINANCE, screening needs PROPERTY_LEASE. */
@RestController
@RequestMapping("/api/v1/property")
@RequiredArgsConstructor
@Tag(name = "Property collections")
public class PropertyCollectionsController {

    private final PropertyCollectionsService service;
    private final FeatureGuard featureGuard;

    public record AssignBody(@NotNull UUID leaseId) {}
    public record StatusBody(@NotBlank String status) {}
    public record ScreeningBody(UUID leaseId, @NotBlank String applicant, String provider) {}
    public record DecisionBody(@NotBlank String status, Integer score, String reportRef, String notes) {}

    private static za.co.handyflow.platform.shared.TenantId tenant() { return TenantContext.getTenantIdAsObject(); }
    private static UUID user() { return TenantContext.getCurrentUserId(); }

    // bank import
    @PostMapping(value = "/bank-import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('PROPERTY_FINANCE')")
    public ResponseEntity<ApiResponse<ImportResult>> upload(@RequestPart("file") MultipartFile file, @RequestParam(required = false) UUID bankAccountId) {
        featureGuard.requireModule("property");
        try {
            return ResponseEntity.ok(ApiResponse.success("Imported", service.importCsv(tenant(), bankAccountId, file.getOriginalFilename(),
                    new String(file.getBytes(), StandardCharsets.UTF_8), user())));
        } catch (IOException e) {
            throw new HandyFlowException("The file could not be read", org.springframework.http.HttpStatus.BAD_REQUEST, "FILE");
        }
    }

    @GetMapping("/bank-lines")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<List<BankLine>>> lines(@RequestParam(required = false) String status) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.lines(tenant(), status == null || status.isBlank() ? null : status.trim().toUpperCase())));
    }

    @PutMapping("/bank-lines/{id}/lease")
    @PreAuthorize("hasAuthority('PROPERTY_FINANCE')")
    public ResponseEntity<ApiResponse<Void>> assign(@PathVariable UUID id, @Valid @RequestBody AssignBody b) {
        featureGuard.requireModule("property");
        service.assign(tenant(), id, b.leaseId());
        return ResponseEntity.ok(ApiResponse.success("Matched", null));
    }

    @PostMapping("/bank-lines/{id}/ignore")
    @PreAuthorize("hasAuthority('PROPERTY_FINANCE')")
    public ResponseEntity<ApiResponse<Void>> ignore(@PathVariable UUID id) {
        featureGuard.requireModule("property");
        service.ignore(tenant(), id);
        return ResponseEntity.ok(ApiResponse.success("Ignored", null));
    }

    @PostMapping("/bank-lines/{id}/post")
    @PreAuthorize("hasAuthority('PROPERTY_FINANCE')")
    public ResponseEntity<ApiResponse<UUID>> post(@PathVariable UUID id) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success("Receipt posted", service.post(tenant(), id, user())));
    }

    @PostMapping("/bank-lines/post-all")
    @PreAuthorize("hasAuthority('PROPERTY_FINANCE')")
    public ResponseEntity<ApiResponse<PostAll>> postAll(@RequestParam(defaultValue = "true") boolean highOnly) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success("Done", service.postAll(tenant(), highOnly, user())));
    }

    // debit orders
    @GetMapping("/debit-orders")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<List<DebitOrder>>> debitOrders() {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.debitOrders(tenant())));
    }

    @PostMapping("/debit-orders")
    @PreAuthorize("hasAuthority('PROPERTY_FINANCE')")
    public ResponseEntity<ApiResponse<UUID>> addDebitOrder(@RequestBody DebitOrderRequest r) {
        featureGuard.requireModule("property");
        return ResponseEntity.status(201).body(ApiResponse.success("Debit order saved", service.addDebitOrder(tenant(), r, user())));
    }

    @PutMapping("/debit-orders/{id}/status")
    @PreAuthorize("hasAuthority('PROPERTY_FINANCE')")
    public ResponseEntity<ApiResponse<Void>> debitStatus(@PathVariable UUID id, @Valid @RequestBody StatusBody b) {
        featureGuard.requireModule("property");
        service.setDebitStatus(tenant(), id, b.status());
        return ResponseEntity.ok(ApiResponse.success("Saved", null));
    }

    @GetMapping(value = "/debit-orders/batch", produces = "text/csv")
    @PreAuthorize("hasAuthority('PROPERTY_FINANCE')")
    public ResponseEntity<byte[]> batch(@RequestParam(required = false) LocalDate date) {
        featureGuard.requireModule("property");
        LocalDate d = date == null ? LocalDate.now() : date;
        String csv = service.batch(tenant(), d, user());
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"debit-orders-" + d + ".csv\"")
                .contentType(MediaType.parseMediaType("text/csv")).body(csv.getBytes(StandardCharsets.UTF_8));
    }

    // screening
    @GetMapping("/screenings")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<List<Screening>>> screenings() {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.screenings(tenant())));
    }

    @PostMapping("/screenings")
    @PreAuthorize("hasAuthority('PROPERTY_LEASE')")
    public ResponseEntity<ApiResponse<UUID>> addScreening(@Valid @RequestBody ScreeningBody b) {
        featureGuard.requireModule("property");
        return ResponseEntity.status(201).body(ApiResponse.success("Saved", service.addScreening(tenant(), b.leaseId(), b.applicant(), b.provider(), user())));
    }

    @PutMapping("/screenings/{id}")
    @PreAuthorize("hasAuthority('PROPERTY_LEASE')")
    public ResponseEntity<ApiResponse<Void>> decide(@PathVariable UUID id, @Valid @RequestBody DecisionBody b) {
        featureGuard.requireModule("property");
        service.decideScreening(tenant(), id, b.status(), b.score(), b.reportRef(), b.notes(), user());
        return ResponseEntity.ok(ApiResponse.success("Saved", null));
    }
}
