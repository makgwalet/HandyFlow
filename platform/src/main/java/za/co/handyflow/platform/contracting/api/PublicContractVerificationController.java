package za.co.handyflow.platform.contracting.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import za.co.handyflow.platform.contracting.application.internal.ClientIpResolver;
import za.co.handyflow.platform.contracting.application.internal.ContractingService;
import za.co.handyflow.platform.contracting.application.internal.PublicSigningRateLimiter;
import za.co.handyflow.platform.contracting.dto.ContractVerificationView;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.HandyFlowException;

/**
 * Anyone holding a contract PDF may check it: they enter the verification code printed on its certificate of completion (or
 * scan its QR code) and see the contract's current status and fingerprint. No login; POST only; rate limited per IP. An unknown
 * code and a malformed one get the same answer.
 */
@RestController
@RequestMapping("/api/v1/public/contracts")
@RequiredArgsConstructor
@Tag(name = "Public contract verification", description = "Check that a contract copy is genuine")
public class PublicContractVerificationController {

    private final ContractingService contracting;
    private final PublicSigningRateLimiter rateLimiter;
    private final ClientIpResolver clientIps;

    public record VerifyRequest(String code) {}

    @PostMapping("/verify")
    @Operation(summary = "Status and fingerprint of the contract with this verification code")
    public ResponseEntity<ApiResponse<ContractVerificationView>> verify(@RequestBody(required = false) VerifyRequest body,
                                                                       HttpServletRequest http) {
        rateLimiter.checkVerify(clientIps.address(http));
        return contracting.verify(body == null ? null : body.code())
                .map(v -> ResponseEntity.ok(ApiResponse.success("Found", v)))
                .orElseThrow(() -> new HandyFlowException("No contract matches that code. Check it against the certificate and try again.",
                        HttpStatus.NOT_FOUND, "CONTRACT_CODE_UNKNOWN"));
    }
}
