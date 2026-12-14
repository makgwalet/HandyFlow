package za.co.handyflow.platform.contracting.application.internal;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.contracting.domain.model.Contract;
import za.co.handyflow.platform.contracting.domain.model.ContractParty;
import za.co.handyflow.platform.contracting.domain.model.ContractSignature;
import za.co.handyflow.platform.contracting.domain.model.ContractVerification;
import za.co.handyflow.platform.contracting.domain.model.HtmlSanitizer;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.shared.document.HtmlPdfDocumentRenderer;

import java.io.ByteArrayOutputStream;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * The contract PDF: the tenant's letterhead and colours, the agreement as signed, an execution page and a certificate of
 * completion with a QR verification code. The layout is {@link ContractDocumentHtml}; the platform's OpenHTMLtoPDF engine
 * ({@link HtmlPdfDocumentRenderer}, LGPL, embedded Liberation fonts, no network) prints it. No iText or OpenPDF.
 */
@Slf4j
@Component
public class ContractPdfGenerator {

    private static final int MAX_SIGNATURE_BYTES = 600_000;

    private final TenantFacade tenants;
    private final HtmlPdfDocumentRenderer renderer;
    private final String frontendUrl;

    public ContractPdfGenerator(TenantFacade tenants, HtmlPdfDocumentRenderer renderer,
                                @Value("${contracting.signing.base-url:http://localhost:5173}") String frontendUrl) {
        this.tenants = tenants;
        this.renderer = renderer;
        this.frontendUrl = frontendUrl == null ? "" : frontendUrl.replaceAll("/+$", "");
    }

    /** The contract as a PDF, branded for its tenant. Parties must already be set on the contract. */
    public byte[] generate(Contract contract, List<ContractSignature> signatures, TenantId tenantId) {
        TenantDetails t = tenants == null ? null : tenants.findTenantDetails(tenantId).orElse(null);
        String color = tenants == null ? null : tenants.findBrandColor(tenantId).orElse(null);
        return generate(contract, signatures, t, color);
    }

    /** Same, with the tenant already loaded (tests, previews). {@code tenant} may be null. */
    public byte[] generate(Contract contract, List<ContractSignature> signatures, TenantDetails tenant, String brandColor) {
        try {
            return renderer.print(ContractDocumentHtml.html(print(contract, signatures, tenant, brandColor, Instant.now())));
        } catch (RuntimeException e) {
            log.error("PDF generation failed for contract={}: {}", contract.getContractNumber(), e.getMessage(), e);
            throw new IllegalStateException("Failed to generate contract PDF", e);
        }
    }

    /** The print HTML, for a web preview or a test. */
    public String html(Contract contract, List<ContractSignature> signatures, TenantDetails tenant, String brandColor) {
        return ContractDocumentHtml.html(print(contract, signatures, tenant, brandColor, Instant.now()));
    }

    /** A readable download name: "CTR-2026-00012 Facilities SLA.pdf", with nothing a header or file system dislikes. */
    public static String fileName(Contract c) {
        String number = c.getContractNumber() == null ? c.getId().toString() : c.getContractNumber();
        String title = c.getTitle() == null ? "" : c.getTitle();
        String raw = (number + " " + title).replaceAll("[^A-Za-z0-9 ._-]", "").replaceAll("\\s+", " ").trim();
        if (raw.length() > 90) raw = raw.substring(0, 90).trim();
        return (raw.isEmpty() ? "contract" : raw) + ".pdf";
    }

    // ── entities to print values ─────────────────────────────────────────────

    ContractPrint print(Contract c, List<ContractSignature> signatures, TenantDetails t, String brandColor, Instant now) {
        String company = t != null && notBlank(t.companyName()) ? t.companyName() : "Company";
        DocumentBranding brand = DocumentBranding.of(company, brandColor, t == null ? null : t.logoUrl(), null, true);
        ContractPrint.Issuer issuer = new ContractPrint.Issuer(company, null,
                t == null ? null : t.vatNumber(), t == null ? null : addressLine(t.address()),
                t == null ? null : t.email(), t == null ? null : t.phone());

        List<ContractParty> parties = new ArrayList<>(c.getParties() == null ? List.of() : c.getParties());
        parties.sort(Comparator.comparingInt(ContractParty::getSigningOrder));
        List<ContractPrint.Signer> signers = new ArrayList<>();
        for (ContractParty p : parties) {
            ContractSignature s = signatures == null ? null : signatures.stream()
                    .filter(x -> p.getId().equals(x.getPartyId()))
                    .max(Comparator.comparing(ContractSignature::getSignedAt, Comparator.nullsFirst(Comparator.naturalOrder())))
                    .orElse(null);
            boolean internal = "INTERNAL".equalsIgnoreCase(p.getPartyType());
            String companyName = notBlank(p.getCompanyName()) ? p.getCompanyName() : internal ? company : null;
            signers.add(new ContractPrint.Signer(p.getFullName(), p.getPartyRole(), companyName, internal, p.getEmail(), p.getPhone(),
                    p.getIdNumber(), p.getSigningOrder(), p.getSigningStatus(),
                    p.getEmailSentAt(), p.getViewedAt(), p.getOtpSentAt(), p.getOtpVerifiedAt(),
                    s != null && s.getSignedAt() != null ? s.getSignedAt() : p.getSignedAt(), p.getDeclinedAt(), p.getDeclineReason(),
                    s != null ? s.getIpAddress() : p.getSignIpAddress(), s != null ? s.getIpSource() : p.getSignIpSource(),
                    s != null ? s.getUserAgent() : p.getSignUserAgent(), s != null ? s.getPhoneLast4() : null,
                    s == null ? null : safeSignature(s.getSignatureData()), s != null && s.getWitnessedByUserId() != null));
        }

        String code = c.getVerifyCode() != null ? c.getVerifyCode()
                : notBlank(c.getBodyHash()) ? ContractVerification.codeFor(c.getId(), c.getBodyHash()) : null;
        String verifyUrl = code == null ? null : frontendUrl + "/verify-contract?code=" + code;

        return new ContractPrint(issuer, brand.accent(), brand.accentSoft(), brand.logoDataUri(), brand.poweredBy(),
                c.getId().toString(), c.getContractNumber(), c.getTitle(), c.getContractType(), c.getStatus(), c.getRevisionNo(),
                c.getValueAmount(), c.getCurrency(), c.getStartDate(), c.getEndDate(), c.isAutoRenew(), c.getRenewalNoticeDays(),
                c.getRequiredSigningMethod(), HtmlSanitizer.clean(c.getBody()), c.getBodyHash(), c.getBodyLockedAt(),
                c.getSentAt(), c.getSignedAt(), c.getTerminatedAt(), c.getTerminationReason(),
                signers, verifyUrl, ContractVerification.display(code), verifyUrl == null ? null : qr(verifyUrl), now);
    }

    static String addressLine(Map<String, String> a) {
        if (a == null) return null;
        List<String> parts = new ArrayList<>();
        for (String k : new String[]{"street", "suburb", "city", "province", "postalCode"}) {
            String v = a.get(k);
            if (notBlank(v)) parts.add(v.trim());
        }
        return parts.isEmpty() ? null : String.join(", ", parts);
    }

    /** A drawn signature is printed only if it really is a PNG or JPEG of sensible size; anything else falls back to the typed name. */
    static String safeSignature(String dataUri) {
        if (dataUri == null || !dataUri.startsWith("data:image/")) return null;
        int comma = dataUri.indexOf(',');
        if (comma < 0 || !dataUri.substring(0, comma).endsWith(";base64")) return null;
        byte[] b;
        try { b = Base64.getMimeDecoder().decode(dataUri.substring(comma + 1)); }
        catch (IllegalArgumentException e) { return null; }
        if (b.length < 8 || b.length > MAX_SIGNATURE_BYTES) return null;
        boolean png = (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G';
        boolean jpg = (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8;
        if (!png && !jpg) return null;
        return "data:" + (png ? "image/png" : "image/jpeg") + ";base64," + Base64.getEncoder().encodeToString(b);
    }

    /** QR code of the verification link as a PNG data URI; null (no QR printed) if it cannot be made. */
    static String qr(String text) {
        try {
            BitMatrix m = new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 300, 300,
                    Map.of(EncodeHintType.MARGIN, 1, EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M));
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            MatrixToImageWriter.writeToStream(m, "PNG", out);
            return "data:image/png;base64," + Base64.getEncoder().encodeToString(out.toByteArray());
        } catch (Exception e) {
            return null;
        }
    }

    private static boolean notBlank(String s) { return s != null && !s.isBlank(); }
}
