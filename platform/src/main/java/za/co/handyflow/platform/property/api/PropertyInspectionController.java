package za.co.handyflow.platform.property.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.property.application.internal.PropertyDocumentService;
import za.co.handyflow.platform.property.application.internal.PropertyInspectionService;
import za.co.handyflow.platform.property.application.internal.PropertyInspectionService.*;
import za.co.handyflow.platform.shared.*;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Inspection reports with items, photos, signing and PDF (PR-13). Reading needs PROPERTY_READ, changing needs PROPERTY_LEASE. */
@RestController
@RequestMapping("/api/v1/property")
@RequiredArgsConstructor
@Tag(name = "Property inspection reports", description = "Room-by-room reports, photos, move-in comparison, signing")
public class PropertyInspectionController {

    private final PropertyInspectionService service;
    private final PropertyDocumentService documents;
    private final FeatureGuard featureGuard;

    private TenantId tenant() { return TenantContext.getTenantIdAsObject(); }
    private UUID user() { try { return TenantContext.getCurrentUserId(); } catch (RuntimeException e) { return null; } }

    @GetMapping("/units/{unitId}/inspection-reports")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<List<ReportRow>>> list(@PathVariable UUID unitId) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.list(tenant(), unitId)));
    }

    @PostMapping("/units/{unitId}/inspection-reports")
    @PreAuthorize("hasAuthority('PROPERTY_LEASE')")
    @Operation(summary = "Start a report (a draft). Add lines and photos, then sign it.")
    public ResponseEntity<ApiResponse<Map<String, UUID>>> create(@PathVariable UUID unitId, @RequestBody CreateReport r) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(Map.of("id", service.create(tenant(), unitId, r))));
    }

    @GetMapping("/units/{unitId}/inspection-reports/{id}")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<ReportView>> get(@PathVariable UUID unitId, @PathVariable UUID id) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.get(tenant(), unitId, id)));
    }

    @PutMapping("/units/{unitId}/inspection-reports/{id}")
    @PreAuthorize("hasAuthority('PROPERTY_LEASE')")
    @Operation(summary = "Save the lines and details of a draft report")
    public ResponseEntity<ApiResponse<ReportView>> save(@PathVariable UUID unitId, @PathVariable UUID id, @RequestBody SaveReport b) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.save(tenant(), unitId, id, b)));
    }

    @PostMapping("/units/{unitId}/inspection-reports/{id}/sign")
    @PreAuthorize("hasAuthority('PROPERTY_LEASE')")
    @Operation(summary = "Sign and lock the report. It gets its number.")
    public ResponseEntity<ApiResponse<ReportView>> sign(@PathVariable UUID unitId, @PathVariable UUID id, @RequestBody SignIn b) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.sign(tenant(), unitId, id, b, user())));
    }

    @DeleteMapping("/units/{unitId}/inspection-reports/{id}")
    @PreAuthorize("hasAuthority('PROPERTY_LEASE')")
    public ResponseEntity<ApiResponse<Void>> delete(@PathVariable UUID unitId, @PathVariable UUID id) {
        featureGuard.requireModule("property");
        service.deleteDraft(tenant(), unitId, id);
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    @PostMapping(value = "/units/{unitId}/inspection-reports/{id}/photos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('PROPERTY_LEASE')")
    @Operation(summary = "Add a photo (JPEG or PNG). It is resized and its hidden data is removed.")
    public ResponseEntity<ApiResponse<PhotoView>> addPhoto(@PathVariable UUID unitId, @PathVariable UUID id, @RequestParam("file") MultipartFile file,
                                                          @RequestParam(required = false) UUID itemId, @RequestParam(required = false) String room, @RequestParam(required = false) String caption) throws IOException {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.addInspectionPhoto(tenant(), unitId, id, itemId, room, caption, file.getOriginalFilename(), file.getBytes(), user())));
    }

    @GetMapping("/units/{unitId}/inspection-reports/{id}/photos")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<List<PhotoView>>> photos(@PathVariable UUID unitId, @PathVariable UUID id) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.inspectionPhotos(tenant(), unitId, id)));
    }

    @GetMapping("/units/{unitId}/inspection-reports/{id}/photos/{photoId}")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<byte[]> photo(@PathVariable UUID unitId, @PathVariable UUID id, @PathVariable UUID photoId) {
        featureGuard.requireModule("property");
        service.get(tenant(), unitId, id);                                  // the report must be this unit's
        return image(service.media(tenant(), "INSPECTION", id, photoId));
    }

    @DeleteMapping("/units/{unitId}/inspection-reports/{id}/photos/{photoId}")
    @PreAuthorize("hasAuthority('PROPERTY_LEASE')")
    public ResponseEntity<ApiResponse<Void>> deletePhoto(@PathVariable UUID unitId, @PathVariable UUID id, @PathVariable UUID photoId) {
        featureGuard.requireModule("property");
        service.deleteInspectionPhoto(tenant(), unitId, id, photoId);
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    @GetMapping(value = "/units/{unitId}/inspection-reports/{id}/pdf", produces = "application/pdf")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<byte[]> pdf(@PathVariable UUID unitId, @PathVariable UUID id) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"Inspection report.pdf\"").contentType(MediaType.APPLICATION_PDF)
                .body(documents.inspectionPdf(tenant(), unitId, id));
    }

    @GetMapping("/leases/{leaseId}/inspection-findings")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    @Operation(summary = "What got worse on the lease's signed move-out report, for deposit deductions")
    public ResponseEntity<ApiResponse<List<Finding>>> findings(@PathVariable UUID leaseId) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.findings(tenant(), leaseId)));
    }

    // ── Photos on maintenance requests (staff) ────────────────────────────────

    @GetMapping("/maintenance/{requestId}/photos")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<List<PhotoView>>> maintenancePhotos(@PathVariable UUID requestId) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.maintenancePhotos(tenant(), requestId)));
    }

    @PostMapping(value = "/maintenance/{requestId}/photos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('PROPERTY_LEASE')")
    public ResponseEntity<ApiResponse<PhotoView>> addMaintenancePhoto(@PathVariable UUID requestId, @RequestParam("file") MultipartFile file, @RequestParam(required = false) String caption) throws IOException {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.addMaintenancePhoto(tenant(), requestId, caption, file.getOriginalFilename(), file.getBytes(), user())));
    }

    @GetMapping("/maintenance/{requestId}/photos/{photoId}")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<byte[]> maintenancePhoto(@PathVariable UUID requestId, @PathVariable UUID photoId) {
        featureGuard.requireModule("property");
        return image(service.media(tenant(), "MAINTENANCE", requestId, photoId));
    }

    @DeleteMapping("/maintenance/{requestId}/photos/{photoId}")
    @PreAuthorize("hasAuthority('PROPERTY_LEASE')")
    public ResponseEntity<ApiResponse<Void>> deleteMaintenancePhoto(@PathVariable UUID requestId, @PathVariable UUID photoId) {
        featureGuard.requireModule("property");
        service.deleteMaintenancePhoto(tenant(), requestId, photoId);
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    static ResponseEntity<byte[]> image(Media m) {
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(m.contentType())).header("X-Content-Type-Options", "nosniff")
                .cacheControl(CacheControl.noStore()).body(m.bytes());
    }
}
