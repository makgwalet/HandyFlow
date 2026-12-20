package za.co.handyflow.platform.insurance.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import za.co.handyflow.platform.insurance.application.internal.InsBrokerPortalService;
import za.co.handyflow.platform.insurance.application.internal.InsBrokerPortalService.Link;
import za.co.handyflow.platform.shared.ApiResponse;

import java.util.UUID;

/**
 * The broker's page. Public (no sign-in); the private link's secret in the address is the credential and is re-checked on every call,
 * the download included. Nothing is cached.
 */
@RestController
@RequestMapping("/api/public/insurance-broker/{token}")
@RequiredArgsConstructor
@Tag(name = "Insurance Broker Portal", description = "Private broker link")
public class InsBrokerPortalController {

    private final InsBrokerPortalService portal;

    private Link link(String token, HttpServletRequest req) { return portal.resolve(token, req.getRemoteAddr()); }

    private static <T> ResponseEntity<ApiResponse<T>> ok(T body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.success(body));
    }

    @GetMapping
    public ResponseEntity<ApiResponse<InsBrokerPortalService.Overview>> overview(@PathVariable String token, HttpServletRequest req) {
        return ok(portal.overview(link(token, req)));
    }

    @GetMapping("/policies/{id}/documents")
    public ResponseEntity<ApiResponse<java.util.List<za.co.handyflow.platform.insurance.dto.InsDetailDtos.DocumentResponse>>> policyDocuments(@PathVariable String token, @PathVariable UUID id, HttpServletRequest req) {
        return ok(portal.policyDocuments(link(token, req), id));
    }

    @PostMapping("/policies/{id}/documents")
    public ResponseEntity<ApiResponse<za.co.handyflow.platform.insurance.dto.InsDetailDtos.DocumentResponse>> uploadPolicyDocument(@PathVariable String token, @PathVariable UUID id,
            @RequestParam("docType") String docType, @RequestParam("file") MultipartFile file, HttpServletRequest req) {
        return ok(portal.uploadPolicyDocument(link(token, req), id, docType, file));
    }

    @GetMapping("/policies/{id}/pdf/{kind}")
    public ResponseEntity<byte[]> pdf(@PathVariable String token, @PathVariable UUID id, @PathVariable String kind, HttpServletRequest req) {
        byte[] body = portal.policyPdf(link(token, req), id, kind);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF).cacheControl(CacheControl.noStore()).header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(kind + ".pdf").build().toString()).body(body);
    }

    @GetMapping("/claims/{id}/documents")
    public ResponseEntity<ApiResponse<java.util.List<za.co.handyflow.platform.insurance.dto.InsDetailDtos.DocumentResponse>>> claimDocuments(@PathVariable String token, @PathVariable UUID id, HttpServletRequest req) {
        return ok(portal.claimDocuments(link(token, req), id));
    }

    @PostMapping("/claims/{id}/documents")
    public ResponseEntity<ApiResponse<za.co.handyflow.platform.insurance.dto.InsDetailDtos.DocumentResponse>> uploadClaimDocument(@PathVariable String token, @PathVariable UUID id,
            @RequestParam("docType") String docType, @RequestParam("file") MultipartFile file, HttpServletRequest req) {
        return ok(portal.uploadClaimDocument(link(token, req), id, docType, file));
    }

    public record NoteBody(String text) {}

    @PostMapping("/claims/{id}/notes")
    public ResponseEntity<ApiResponse<Void>> note(@PathVariable String token, @PathVariable UUID id, @RequestBody NoteBody body, HttpServletRequest req) {
        portal.addClaimNote(link(token, req), id, body == null ? null : body.text());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.success("Note added", null));
    }
}
