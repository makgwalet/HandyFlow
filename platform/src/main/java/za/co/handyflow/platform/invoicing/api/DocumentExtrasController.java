package za.co.handyflow.platform.invoicing.api;

import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import za.co.handyflow.platform.invoicing.application.internal.AttachmentService;
import za.co.handyflow.platform.invoicing.application.internal.BranchService;
import za.co.handyflow.platform.invoicing.application.internal.CurrencyRules;
import za.co.handyflow.platform.invoicing.application.internal.CurrencyService;
import za.co.handyflow.platform.invoicing.application.internal.CustomFieldService;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Custom fields and attached files on quotes and invoices. {@code kind} is "invoices" or "quotes". */
@RestController
@RequestMapping("/api/v1/invoicing")
@RequiredArgsConstructor
public class DocumentExtrasController {

    private final CustomFieldService fields;
    private final AttachmentService attachments;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private BranchService branchService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private CurrencyService currencyService;

    public record CurrencyList(List<String> supported, Map<String, java.math.BigDecimal> lastRates) {}

    public record FieldBody(String appliesTo, String label, String type, boolean required, boolean print) {}
    public record FieldEdit(String label, boolean required, boolean print, boolean active) {}
    public record ValuesBody(Map<UUID, String> values) {}
    public record ValuesView(List<CustomFieldService.Field> fields, Map<UUID, String> values) {}

    private static String type(String kind) {
        if ("invoices".equals(kind)) return "INVOICE";
        if ("quotes".equals(kind)) return "QUOTE";
        throw new IllegalArgumentException("Unknown document kind");
    }

    private void guard(String kind, UUID id) {
        if (branchService != null)
            branchService.requireAccess(TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId(), kind, id, "invoices".equals(kind) ? "Invoice" : "Quote");
    }

    @GetMapping("/custom-fields")
    @PreAuthorize("hasAuthority('INVOICE_READ')")
    @Operation(summary = "The custom fields for quotes or invoices (appliesTo=QUOTE or INVOICE)")
    public ResponseEntity<ApiResponse<List<CustomFieldService.Field>>> listFields(@RequestParam String appliesTo, @RequestParam(defaultValue = "false") boolean all) {
        return ResponseEntity.ok(ApiResponse.success(fields.fields(TenantContext.getTenantIdAsObject(), appliesTo, !all)));
    }

    @PostMapping("/custom-fields")
    @PreAuthorize("hasAuthority('SETTINGS_MANAGE')")
    @Operation(summary = "Add a custom field")
    public ResponseEntity<ApiResponse<CustomFieldService.Field>> addField(@RequestBody FieldBody b) {
        return ResponseEntity.ok(ApiResponse.success(fields.create(TenantContext.getTenantIdAsObject(), b.appliesTo(), b.label(), b.type(), b.required(), b.print())));
    }

    @PutMapping("/custom-fields/{id}")
    @PreAuthorize("hasAuthority('SETTINGS_MANAGE')")
    @Operation(summary = "Rename a custom field, or change whether it is required, printed or in use")
    public ResponseEntity<ApiResponse<Void>> editField(@PathVariable UUID id, @RequestBody FieldEdit b) {
        fields.update(TenantContext.getTenantIdAsObject(), id, b.label(), b.required(), b.print(), b.active());
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    @GetMapping("/{kind}/{id}/custom-values")
    @PreAuthorize("hasAuthority('INVOICE_READ')")
    @Operation(summary = "The active custom fields for this document and their values")
    public ResponseEntity<ApiResponse<ValuesView>> values(@PathVariable String kind, @PathVariable UUID id) {
        guard(kind, id);
        var t = TenantContext.getTenantIdAsObject();
        return ResponseEntity.ok(ApiResponse.success(new ValuesView(fields.fields(t, type(kind), true), fields.values(t, id))));
    }

    @PutMapping("/{kind}/{id}/custom-values")
    @PreAuthorize("hasAuthority('INVOICE_CREATE')")
    @Operation(summary = "Save the custom field values of this document")
    public ResponseEntity<ApiResponse<Void>> saveValues(@PathVariable String kind, @PathVariable UUID id, @RequestBody ValuesBody b) {
        guard(kind, id);
        fields.saveValues(TenantContext.getTenantIdAsObject(), type(kind), id, b.values());
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    @GetMapping("/{kind}/{id}/attachments")
    @PreAuthorize("hasAuthority('INVOICE_READ')")
    @Operation(summary = "Files attached to this document")
    public ResponseEntity<ApiResponse<List<AttachmentService.Attachment>>> listAttachments(@PathVariable String kind, @PathVariable UUID id) {
        guard(kind, id);
        return ResponseEntity.ok(ApiResponse.success(attachments.list(TenantContext.getTenantIdAsObject(), type(kind), id)));
    }

    @PostMapping(value = "/{kind}/{id}/attachments", consumes = "multipart/form-data")
    @PreAuthorize("hasAuthority('INVOICE_CREATE')")
    @Operation(summary = "Attach a file (PDF, image, Word, Excel, CSV or text; up to 10 MB) to this document")
    public ResponseEntity<ApiResponse<AttachmentService.Attachment>> attach(@PathVariable String kind, @PathVariable UUID id, @RequestParam("file") MultipartFile file) throws IOException {
        guard(kind, id);
        return ResponseEntity.ok(ApiResponse.success(attachments.add(TenantContext.getTenantIdAsObject(), type(kind), id,
                file.getOriginalFilename(), file.getContentType(), file.getBytes(), TenantContext.getCurrentUserId())));
    }

    @GetMapping("/{kind}/{id}/attachments/{attachmentId}")
    @PreAuthorize("hasAuthority('INVOICE_READ')")
    @Operation(summary = "Download an attached file")
    public ResponseEntity<byte[]> download(@PathVariable String kind, @PathVariable UUID id, @PathVariable UUID attachmentId) {
        guard(kind, id);
        var d = attachments.download(TenantContext.getTenantIdAsObject(), type(kind), id, attachmentId);
        MediaType mt = d.contentType() == null ? MediaType.APPLICATION_OCTET_STREAM : MediaType.parseMediaType(d.contentType());
        return ResponseEntity.ok().contentType(mt)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(d.fileName()).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(d.content());
    }

    @DeleteMapping("/{kind}/{id}/attachments/{attachmentId}")
    @PreAuthorize("hasAuthority('INVOICE_CREATE')")
    @Operation(summary = "Remove an attached file")
    public ResponseEntity<ApiResponse<Void>> remove(@PathVariable String kind, @PathVariable UUID id, @PathVariable UUID attachmentId) {
        guard(kind, id);
        attachments.remove(TenantContext.getTenantIdAsObject(), type(kind), id, attachmentId);
        return ResponseEntity.ok(ApiResponse.success(null));
    }

    @GetMapping("/currencies")
    @PreAuthorize("hasAuthority('INVOICE_READ')")
    @Operation(summary = "The foreign currencies a document can be written in, with the last rate used for each")
    public ResponseEntity<ApiResponse<CurrencyList>> currencies() {
        var rates = currencyService == null ? Map.<String, java.math.BigDecimal>of() : currencyService.lastRates(TenantContext.getTenantIdAsObject());
        return ResponseEntity.ok(ApiResponse.success(new CurrencyList(CurrencyRules.SUPPORTED, rates)));
    }

    @GetMapping("/{kind}/{id}/currency")
    @PreAuthorize("hasAuthority('INVOICE_READ')")
    @Operation(summary = "The foreign prices and totals of a document; empty for a rand document")
    public ResponseEntity<ApiResponse<CurrencyService.View>> currency(@PathVariable String kind, @PathVariable UUID id) {
        type(kind);
        guard(kind, id);
        return ResponseEntity.ok(ApiResponse.success(currencyService == null ? null : currencyService.view(kind, id, TenantContext.getTenantIdAsObject())));
    }
}
