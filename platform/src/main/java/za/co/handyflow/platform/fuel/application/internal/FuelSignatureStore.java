package za.co.handyflow.platform.fuel.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.fuel.domain.model.FuelDelivery;
import za.co.handyflow.platform.fuel.domain.model.FuelDeliveryEvidence;
import za.co.handyflow.platform.fuel.domain.repository.FuelDeliveryEvidenceRepository;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.FileStorageService;

import java.io.IOException;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

/**
 * The receiver's signature on a delivery (Fuel audit P0-1 and P0-3).
 *
 * The POD screen sends the signature as an image data URI, several KB long. It used to go straight into
 * fuel_delivery.receiver_signature_url (VARCHAR(500)), so every real signature failed to save. Now the image is
 * stored as a SIGNATURE evidence file and the column holds only "evidence:<id>".
 *
 * Only PNG, JPEG or WebP data URIs are accepted. A URL is refused, and {@link #read} never opens one, so the
 * receipt PDF cannot be made to fetch internal addresses.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FuelSignatureStore {

    public static final String REF_PREFIX = "evidence:";
    /** A drawn signature is a few KB to a few hundred KB; a photo of one stays well under this. */
    public static final int MAX_BYTES = 1024 * 1024;

    private final FuelDeliveryEvidenceRepository evidence;
    private final FileStorageService storage;

    /**
     * Turns what the POD screen sent into what the delivery row keeps.
     * @return null for no signature, the value unchanged if it is already a stored reference, otherwise "evidence:<id>"
     * @throws IllegalArgumentException if the value is not an image data URI
     */
    public String store(TenantId tenantId, FuelDelivery d, String submitted, UUID by) {
        if (submitted == null || submitted.isBlank()) return null;
        String v = submitted.trim();
        if (PodSignatureRules.isReference(v)) {
            // Only a signature already filed against this delivery may be reused.
            UUID id = PodSignatureRules.referenceId(v);
            boolean own = evidence.findOne(tenantId, id).map(e -> d.getId().equals(e.getDeliveryId())).orElse(false);
            if (!own) throw new IllegalArgumentException("That signature does not belong to this delivery.");
            return v;
        }
        PodSignatureRules.Decoded img = PodSignatureRules.decode(v, MAX_BYTES);
        String name = "signature." + img.extension();
        String key;
        try {
            key = storage.store("fuel/evidence/" + tenantId + "/" + d.getId(), name, img.contentType(), img.bytes());
        } catch (IOException ex) {
            log.warn("Could not store the signature for delivery {}", d.getId(), ex);
            throw new IllegalStateException("The signature could not be saved. Try again.");
        }
        try {
            FuelDeliveryEvidence e = FuelDeliveryEvidence.createFile(tenantId, d.getId(), "SIGNATURE", key,
                    img.contentType(), img.bytes().length, name, "Receiver signature on completion", by);
            return REF_PREFIX + evidence.save(e).getId();
        } catch (RuntimeException ex) {
            try { storage.delete(key); } catch (IOException | RuntimeException ignored) { log.warn("Could not remove orphaned signature file {}", key); }
            throw ex;
        }
    }

    /**
     * The signature image for a document, if there is one. Never fetches a URL.
     * Reads stored evidence, or decodes an old inline data URI (rows saved before this change).
     */
    public Optional<byte[]> read(TenantId tenantId, String ref) {
        if (ref == null || ref.isBlank()) return Optional.empty();
        String v = ref.trim();
        try {
            if (PodSignatureRules.isReference(v)) {
                return evidence.findOne(tenantId, PodSignatureRules.referenceId(v))
                        .filter(FuelDeliveryEvidence::isFileStored)
                        .map(e -> {
                            try { return storage.retrieve(e.getFileRef()); }
                            catch (IOException ex) { throw new IllegalStateException(ex); }
                        });
            }
            if (v.startsWith("data:")) return Optional.of(PodSignatureRules.decode(v, MAX_BYTES).bytes());
        } catch (RuntimeException ex) {
            log.warn("Could not read signature {}: {}", v.length() > 60 ? v.substring(0, 60) + "…" : v, ex.getMessage());
            return Optional.empty();
        }
        log.warn("Ignored a signature that is neither stored evidence nor an image data URI");
        return Optional.empty();
    }

    /** Plain rules, no Spring: parsing and checking what the POD screen sends. */
    public static final class PodSignatureRules {
        private PodSignatureRules() {}

        public record Decoded(byte[] bytes, String contentType, String extension) {}

        public static boolean isReference(String v) {
            return v != null && v.startsWith(REF_PREFIX);
        }

        public static UUID referenceId(String v) {
            try { return UUID.fromString(v.substring(REF_PREFIX.length())); }
            catch (RuntimeException ex) { throw new IllegalArgumentException("The signature reference is not valid."); }
        }

        /** Accepts data:image/(png|jpeg|webp);base64,… whose bytes really are that image type. */
        public static Decoded decode(String v, int maxBytes) {
            String bad = "The signature must be a PNG, JPEG or WebP image.";
            if (v == null || !v.startsWith("data:")) throw new IllegalArgumentException(bad);
            int comma = v.indexOf(',');
            if (comma < 0) throw new IllegalArgumentException(bad);
            String header = v.substring(5, comma).toLowerCase(java.util.Locale.ROOT);
            if (!header.endsWith(";base64")) throw new IllegalArgumentException(bad);
            // Base64 is 4 characters per 3 bytes; refuse an oversized payload before decoding it.
            if ((long) (v.length() - comma - 1) * 3 / 4 > maxBytes + 3) throw new IllegalArgumentException("The signature image is too large.");
            byte[] bytes;
            try { bytes = Base64.getMimeDecoder().decode(v.substring(comma + 1)); }
            catch (IllegalArgumentException ex) { throw new IllegalArgumentException(bad); }
            if (bytes.length == 0) throw new IllegalArgumentException(bad);
            if (bytes.length > maxBytes) throw new IllegalArgumentException("The signature image is too large.");
            String sniffed = FuelEvidenceFileService.sniff(bytes);
            if (sniffed == null || !sniffed.startsWith("image/")) throw new IllegalArgumentException(bad);
            String ext = switch (sniffed) { case "image/jpeg" -> "jpg"; case "image/webp" -> "webp"; default -> "png"; };
            return new Decoded(bytes, sniffed, ext);
        }
    }
}
