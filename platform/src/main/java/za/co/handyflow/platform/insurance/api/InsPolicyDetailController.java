package za.co.handyflow.platform.insurance.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.insurance.application.internal.InsAccess;
import za.co.handyflow.platform.insurance.application.internal.InsCoverService;
import za.co.handyflow.platform.insurance.application.internal.InsPolicyDetailService;
import za.co.handyflow.platform.insurance.dto.InsDetailDtos.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

/** A policy's items, contacts and documents, and the cover overview. Reads: any Insurance permission. Writes: MANAGE or ADMIN. */
@RestController
@RequestMapping("/api/v1/insurance")
@RequiredArgsConstructor
@Tag(name = "Insurance", description = "Policy schedule, contacts, documents and the cover overview")
public class InsPolicyDetailController {

    private static final String READ = InsPermissions.POLICY_READ;
    private static final String WRITE = InsPermissions.POLICY_MANAGE;
    private static final String DOCS = InsPermissions.DOCUMENT_MANAGE;

    private final InsPolicyDetailService service;
    private final InsCoverService cover;
    private final InsAccess access;
    private final FeatureGuard featureGuard;

    private static <T> ResponseEntity<ApiResponse<T>> ok(T body) { return ResponseEntity.ok(ApiResponse.success(body)); }

    @GetMapping("/overview")
    @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<Overview>> overview() {
        featureGuard.requireModule("insurance");
        return ok(service.overview(TenantContext.getTenantIdAsObject()));
    }

    // cover gap and asset lookup
    @GetMapping("/cover-gap")
    @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<CoverGap>> coverGap() {
        featureGuard.requireModule("insurance");
        access.requireWholeBook(TenantContext.getTenantIdAsObject());
        return ok(cover.gap(TenantContext.getTenantIdAsObject()));
    }

    @GetMapping("/assets")
    @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<AssetHit>>> assets(@RequestParam(required = false) String q) {
        featureGuard.requireModule("insurance");
        return ok(cover.lookup(TenantContext.getTenantIdAsObject(), q));
    }

    @GetMapping("/assets/{source}/{assetId}/cover")
    @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<AssetCover>> assetCover(@PathVariable String source, @PathVariable UUID assetId) {
        featureGuard.requireModule("insurance");
        access.requireWholeBook(TenantContext.getTenantIdAsObject());
        return ok(cover.coverFor(TenantContext.getTenantIdAsObject(), source, assetId));
    }

    @PostMapping("/cover-gap/exclusions")
    @PreAuthorize(WRITE)
    public ResponseEntity<ApiResponse<Void>> exclude(@Valid @RequestBody ExcludeRequest req) {
        featureGuard.requireModule("insurance");
        access.requireWholeBook(TenantContext.getTenantIdAsObject());
        cover.exclude(TenantContext.getTenantIdAsObject(), req);
        return ResponseEntity.ok(ApiResponse.success("Marked as not needed", null));
    }

    @DeleteMapping("/cover-gap/exclusions/{source}/{assetId}")
    @PreAuthorize(WRITE)
    public ResponseEntity<ApiResponse<Void>> include(@PathVariable String source, @PathVariable UUID assetId) {
        featureGuard.requireModule("insurance");
        access.requireWholeBook(TenantContext.getTenantIdAsObject());
        cover.include(TenantContext.getTenantIdAsObject(), source, assetId);
        return ResponseEntity.ok(ApiResponse.success("Back in the report", null));
    }

    // items
    @GetMapping("/policies/{id}/items")
    @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<ItemResponse>>> items(@PathVariable UUID id) {
        featureGuard.requireModule("insurance");
        return ok(service.items(TenantContext.getTenantIdAsObject(), id));
    }

    @PostMapping("/policies/{id}/items")
    @PreAuthorize(WRITE)
    public ResponseEntity<ApiResponse<ItemResponse>> addItem(@PathVariable UUID id, @Valid @RequestBody ItemRequest req) {
        featureGuard.requireModule("insurance");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Item added", service.addItem(TenantContext.getTenantIdAsObject(), id, req)));
    }

    @PutMapping("/policies/{id}/items/{itemId}")
    @PreAuthorize(WRITE)
    public ResponseEntity<ApiResponse<ItemResponse>> updateItem(@PathVariable UUID id, @PathVariable UUID itemId, @Valid @RequestBody ItemRequest req) {
        featureGuard.requireModule("insurance");
        return ok(service.updateItem(TenantContext.getTenantIdAsObject(), id, itemId, req));
    }

    @DeleteMapping("/policies/{id}/items/{itemId}")
    @PreAuthorize(WRITE)
    public ResponseEntity<ApiResponse<Void>> deleteItem(@PathVariable UUID id, @PathVariable UUID itemId) {
        featureGuard.requireModule("insurance");
        service.deleteItem(TenantContext.getTenantIdAsObject(), id, itemId);
        return ResponseEntity.ok(ApiResponse.success("Item removed", null));
    }

    // contacts
    @GetMapping("/policies/{id}/contacts")
    @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<ContactResponse>>> contacts(@PathVariable UUID id) {
        featureGuard.requireModule("insurance");
        return ok(service.contacts(TenantContext.getTenantIdAsObject(), id));
    }

    @PostMapping("/policies/{id}/contacts")
    @PreAuthorize(WRITE)
    public ResponseEntity<ApiResponse<ContactResponse>> addContact(@PathVariable UUID id, @Valid @RequestBody ContactRequest req) {
        featureGuard.requireModule("insurance");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Contact added", service.addContact(TenantContext.getTenantIdAsObject(), id, req)));
    }

    @DeleteMapping("/policies/{id}/contacts/{contactId}")
    @PreAuthorize(WRITE)
    public ResponseEntity<ApiResponse<Void>> deleteContact(@PathVariable UUID id, @PathVariable UUID contactId) {
        featureGuard.requireModule("insurance");
        service.deleteContact(TenantContext.getTenantIdAsObject(), id, contactId);
        return ResponseEntity.ok(ApiResponse.success("Contact removed", null));
    }

    // documents
    @GetMapping("/policies/{id}/documents")
    @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<DocumentResponse>>> documents(@PathVariable UUID id) {
        featureGuard.requireModule("insurance");
        return ok(service.documents(TenantContext.getTenantIdAsObject(), id));
    }

    @PostMapping(value = "/policies/{id}/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(DOCS)
    public ResponseEntity<ApiResponse<DocumentResponse>> upload(@PathVariable UUID id, @RequestParam("docType") String docType, @RequestParam("file") MultipartFile file) {
        featureGuard.requireModule("insurance");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Document added", service.upload(TenantContext.getTenantIdAsObject(), id, docType, file)));
    }

    @GetMapping("/policies/{id}/documents/{docId}/download")
    @PreAuthorize(READ)
    public ResponseEntity<byte[]> download(@PathVariable UUID id, @PathVariable UUID docId) {
        featureGuard.requireModule("insurance");
        InsPolicyDetailService.Download d = service.download(TenantContext.getTenantIdAsObject(), id, docId);
        MediaType type = MediaType.APPLICATION_OCTET_STREAM;
        try { if (d.contentType() != null) type = MediaType.parseMediaType(d.contentType()); } catch (RuntimeException ignored) { /* keep octet-stream */ }
        return ResponseEntity.ok()
                .contentType(type)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(d.fileName(), StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(d.bytes());
    }

    @DeleteMapping("/policies/{id}/documents/{docId}")
    @PreAuthorize(DOCS)
    public ResponseEntity<ApiResponse<Void>> deleteDocument(@PathVariable UUID id, @PathVariable UUID docId) {
        featureGuard.requireModule("insurance");
        service.deleteDocument(TenantContext.getTenantIdAsObject(), id, docId);
        return ResponseEntity.ok(ApiResponse.success("Document removed", null));
    }
}
