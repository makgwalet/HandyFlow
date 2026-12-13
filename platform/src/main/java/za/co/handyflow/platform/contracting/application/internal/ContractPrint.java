package za.co.handyflow.platform.contracting.application.internal;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Everything the contract PDF shows, as plain values. {@link ContractPdfGenerator} fills it from the entities;
 * {@link ContractDocumentHtml} turns it into print HTML. Keeping this free of JPA and Spring means the layout can be
 * built and checked without a database or a running application.
 *
 * <p>Text here is raw (not escaped): {@link ContractDocumentHtml} escapes every value except {@link #bodyHtml}, which
 * must already have been through {@code HtmlSanitizer}.
 */
public record ContractPrint(
        Issuer issuer,
        String accent,            // validated #RRGGBB
        String accentSoft,        // validated #RRGGBB
        String logoDataUri,       // validated PNG/JPEG/GIF data URI, or null
        boolean poweredBy,

        String contractId,
        String number,
        String title,
        String contractType,      // e.g. SERVICE_LEVEL
        String status,            // DRAFT, UNDER_REVIEW, SENT, SIGNED, TERMINATED, WITHDRAWN, EXPIRED, ARCHIVED
        int revisionNo,
        java.math.BigDecimal value,
        String currency,
        LocalDate startDate,
        LocalDate endDate,
        boolean autoRenew,
        int renewalNoticeDays,
        String requiredSigningMethod,
        String bodyHtml,          // sanitised
        String bodyHash,
        Instant bodyLockedAt,
        Instant sentAt,
        Instant signedAt,
        Instant terminatedAt,
        String terminationReason,

        List<Signer> signers,
        String verifyUrl,         // null when the contract has no fingerprint yet
        String verifyCode,
        String qrDataUri,         // PNG data URI of verifyUrl, or null
        Instant generatedAt) {

    public ContractPrint {
        signers = signers == null ? List.of() : List.copyOf(signers);
    }

    /** The organisation issuing the contract (the tenant). Lines are already composed; blank ones are skipped. */
    public record Issuer(String name, String registrationNumber, String vatNumber, String addressLine,
                         String email, String phone) {}

    /**
     * One party. {@code internal} is the tenant's own side. Contact and identity values are raw; the HTML masks the
     * phone and identity number. {@code signatureImage} is a validated PNG/JPEG data URI or null.
     */
    public record Signer(String fullName, String role, String companyName, boolean internal, String email,
                         String phone, String idNumber, int signingOrder, String signingStatus,
                         Instant emailSentAt, Instant viewedAt, Instant otpSentAt, Instant otpVerifiedAt,
                         Instant signedAt, Instant declinedAt, String declineReason,
                         String ipAddress, String ipSource, String userAgent, String phoneLast4,
                         String signatureImage, boolean witnessed) {

        public boolean signed() { return "SIGNED".equals(signingStatus) && signedAt != null; }
        public boolean declined() { return "DECLINED".equals(signingStatus); }
    }
}
