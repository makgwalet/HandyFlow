package za.co.handyflow.platform.auditor.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.auditor.application.internal.FirmRequestBridgeService;
import za.co.handyflow.platform.auditor.dto.EvidenceRequestDtos.RequestView;
import za.co.handyflow.platform.evidence.application.EvidenceFacade;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/**
 * An audit firm's view of the requests it has sent into a linked business's evidence requests. The firm is the caller (its own tenant and its own AUDITPRACTICE_*
 * permissions); every call checks that the link to the business is still active and allows requests.
 */
@RestController("auditorFirmRequestBridgeController")
@RequestMapping("/api/v1/audit-practice/engagements/{id}/client-requests")
@RequiredArgsConstructor
@Tag(name = "Audit Practice - Client requests", description = "Send a request item to the client's evidence requests and follow it")
public class FirmRequestBridgeController {

    private static final String READ = "hasAnyAuthority('AUDITPRACTICE_READ','AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";
    private static final String MANAGE = "hasAnyAuthority('AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";

    private final FirmRequestBridgeService service;

    private static TenantId firm() { return TenantContext.getTenantIdAsObject(); }
    private static <T> ResponseEntity<ApiResponse<T>> ok(T body) { return ResponseEntity.ok(ApiResponse.success(body)); }

    @GetMapping @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<FirmRequestBridgeService.Row>>> list(@PathVariable UUID id) { return ok(service.list(firm(), id)); }

    @PostMapping("/{item}") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<FirmRequestBridgeService.Row>> send(@PathVariable UUID id, @PathVariable UUID item) {
        return ok(service.send(firm(), id, item, TenantContext.getCurrentUserId()));
    }

    @GetMapping("/{item}") @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<RequestView>> detail(@PathVariable UUID id, @PathVariable UUID item) { return ok(service.detail(firm(), id, item)); }

    @PostMapping("/{item}/approve") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<RequestView>> approve(@PathVariable UUID id, @PathVariable UUID item, @RequestBody FirmRequestBridgeService.TextBody b) {
        return ok(service.approve(firm(), id, item, b == null ? null : b.text(), TenantContext.getCurrentUserId()));
    }

    @PostMapping("/{item}/send-back") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<RequestView>> sendBack(@PathVariable UUID id, @PathVariable UUID item, @RequestBody FirmRequestBridgeService.TextBody b) {
        return ok(service.sendBack(firm(), id, item, b == null ? null : b.text(), TenantContext.getCurrentUserId()));
    }

    @PostMapping("/{item}/comments") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<RequestView>> comment(@PathVariable UUID id, @PathVariable UUID item, @RequestBody FirmRequestBridgeService.TextBody b) {
        return ok(service.comment(firm(), id, item, b == null ? null : b.text(), TenantContext.getCurrentUserId()));
    }

    @GetMapping("/{item}/files/{evidenceId}") @PreAuthorize(READ)
    public ResponseEntity<byte[]> download(@PathVariable UUID id, @PathVariable UUID item, @PathVariable UUID evidenceId) {
        EvidenceFacade.DownloadedEvidence f = service.download(firm(), id, item, evidenceId, TenantContext.getCurrentUserId());
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + f.fileName() + "\"")
                .contentType(MediaType.parseMediaType(f.contentType())).body(f.content());
    }
}
