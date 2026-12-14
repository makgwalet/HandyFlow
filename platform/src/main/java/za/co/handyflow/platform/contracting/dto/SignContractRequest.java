package za.co.handyflow.platform.contracting.dto;

import jakarta.validation.constraints.NotBlank;

public record SignContractRequest(
        @NotBlank String otpCode,
        String signatureData,
        /** The signer ticked that they have read the contract and agree to sign it electronically. Required on the public signing page. */
        Boolean consent
) {
    /** Staff recording a signature for someone (witnessed) and tests: no tick is asked of them here. */
    public SignContractRequest(String otpCode, String signatureData) {
        this(otpCode, signatureData, Boolean.TRUE);
    }
}