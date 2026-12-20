package za.co.handyflow.platform.insurance.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.insurance.application.internal.InsDocumentMailService;
import za.co.handyflow.platform.insurance.application.internal.InsDocumentMailService.MailRequest;
import za.co.handyflow.platform.insurance.application.internal.InsDocumentService;
import za.co.handyflow.platform.insurance.domain.model.DocumentMailRules;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.UUID;

/** Insurance PDFs: policy schedule, proof of cover, renewal comparison and the claim pack. */
@RestController
@RequestMapping("/api/v1/insurance")
@RequiredArgsConstructor
@Tag(name = "Insurance", description = "Insurance PDFs")
public class InsDocumentController {

    private final InsDocumentService service;
    private final InsDocumentMailService mail;
    private final FeatureGuard featureGuard;

    private static ResponseEntity<byte[]> pdf(byte[] body, String name) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(name).build().toString())
                .header("X-Content-Type-Options", "nosniff").body(body);
    }

    @GetMapping("/policies/{id}/pdf/schedule")
    @PreAuthorize(InsPermissions.POLICY_READ)
    public ResponseEntity<byte[]> schedule(@PathVariable UUID id) {
        featureGuard.requireModule("insurance");
        return pdf(service.schedule(TenantContext.getTenantIdAsObject(), id), "policy-schedule.pdf");
    }

    @GetMapping("/policies/{id}/pdf/proof-of-cover")
    @PreAuthorize(InsPermissions.POLICY_READ)
    public ResponseEntity<byte[]> proof(@PathVariable UUID id) {
        featureGuard.requireModule("insurance");
        return pdf(service.proofOfCover(TenantContext.getTenantIdAsObject(), id), "proof-of-cover.pdf");
    }

    @GetMapping("/policies/{id}/pdf/renewal-comparison")
    @PreAuthorize(InsPermissions.POLICY_READ)
    public ResponseEntity<byte[]> comparison(@PathVariable UUID id) {
        featureGuard.requireModule("insurance");
        return pdf(service.renewalComparison(TenantContext.getTenantIdAsObject(), id), "renewal-comparison.pdf");
    }

    @GetMapping("/claims/{id}/pdf")
    @PreAuthorize(InsPermissions.CLAIM_READ)
    public ResponseEntity<byte[]> claim(@PathVariable UUID id) {
        featureGuard.requireModule("insurance");
        return pdf(service.claimPack(TenantContext.getTenantIdAsObject(), id), "claim-pack.pdf");
    }

    private static String kindOf(String slug) {
        return switch (slug) {
            case "schedule" -> DocumentMailRules.SCHEDULE;
            case "proof-of-cover" -> DocumentMailRules.PROOF_OF_COVER;
            case "renewal-comparison" -> DocumentMailRules.RENEWAL_COMPARISON;
            default -> slug;   // refused by the service as an unknown document
        };
    }

    @PostMapping("/policies/{id}/pdf/{kind}/email")
    @PreAuthorize(InsPermissions.EXPORT)
    public ResponseEntity<ApiResponse<Void>> emailPolicyPdf(@PathVariable UUID id, @PathVariable String kind, @RequestBody MailRequest req) {
        featureGuard.requireModule("insurance");
        mail.sendPolicyPdf(TenantContext.getTenantIdAsObject(), id, kindOf(kind), req);
        return ResponseEntity.ok(ApiResponse.success("Email sent", null));
    }

    @PostMapping("/claims/{id}/pdf/email")
    @PreAuthorize(InsPermissions.EXPORT)
    public ResponseEntity<ApiResponse<Void>> emailClaimPack(@PathVariable UUID id, @RequestBody MailRequest req) {
        featureGuard.requireModule("insurance");
        mail.sendClaimPack(TenantContext.getTenantIdAsObject(), id, req);
        return ResponseEntity.ok(ApiResponse.success("Email sent", null));
    }
}
