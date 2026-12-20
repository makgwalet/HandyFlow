package za.co.handyflow.platform.property.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import za.co.handyflow.platform.property.application.internal.PropertyInspectionService;
import za.co.handyflow.platform.property.application.internal.PropertyInspectionService.PhotoView;
import za.co.handyflow.platform.shared.ApiResponse;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

/** A tenant's pictures on their own maintenance request (PR-13). Every call is checked against the caller's own lease grant. */
@RestController
@RequestMapping("/api/v1/property/portal/leases/{leaseId}/maintenance/{requestId}/photos")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('PORTAL_USER')")
@Tag(name = "Property Tenant Portal photos", description = "Pictures on maintenance requests")
public class PropPortalMediaController {

    private final PropertyInspectionService service;

    private UUID user() { return UUID.fromString(SecurityContextHolder.getContext().getAuthentication().getPrincipal().toString()); }

    @GetMapping
    public ResponseEntity<ApiResponse<List<PhotoView>>> list(@PathVariable UUID leaseId, @PathVariable UUID requestId) {
        return ResponseEntity.ok(ApiResponse.success(service.portalMaintenancePhotos(user(), leaseId, requestId)));
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<PhotoView>> add(@PathVariable UUID leaseId, @PathVariable UUID requestId, @RequestParam("file") MultipartFile file,
                                                     @RequestParam(required = false) String caption) throws IOException {
        return ResponseEntity.ok(ApiResponse.success(service.addPortalMaintenancePhoto(user(), leaseId, requestId, caption, file.getOriginalFilename(), file.getBytes())));
    }

    @GetMapping("/{photoId}")
    public ResponseEntity<byte[]> photo(@PathVariable UUID leaseId, @PathVariable UUID requestId, @PathVariable UUID photoId) {
        return PropertyInspectionController.image(service.portalMedia(user(), leaseId, requestId, photoId));
    }
}
