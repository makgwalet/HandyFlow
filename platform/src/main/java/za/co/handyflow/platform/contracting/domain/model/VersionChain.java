package za.co.handyflow.platform.contracting.domain.model;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.UUID;

/**
 * Each saved version of a contract body carries a fingerprint (SHA-256) that includes the fingerprint of the version before it. Changing or
 * removing a saved version afterwards breaks every fingerprint after it, so tampering shows. Versions saved before this existed have no
 * fingerprint; they are skipped and the chain starts at the first one that has one. Pure, no database.
 */
public final class VersionChain {
    private VersionChain() {}

    /** One version as the check sees it. {@code hash} and {@code prevHash} are null on versions that predate the chain. */
    public record Link(int versionNo, UUID contractId, String body, String source, String prevHash, String hash) {}

    /** Result of a check: {@code brokenAt} is the first version number whose fingerprint does not hold, or 0 when all hold. */
    public record Result(boolean intact, int checked, int skipped, int brokenAt) {}

    public static String hash(String prevHash, UUID contractId, int versionNo, String body, String source) {
        String text = (prevHash == null ? "" : prevHash) + "\n" + contractId + "\n" + versionNo + "\n" + (source == null ? "" : source)
                + "\n" + (body == null ? "" : body);
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(64);
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Checks versions given oldest first. */
    public static Result verify(List<Link> oldestFirst) {
        String prev = null;
        int checked = 0, skipped = 0;
        for (Link l : oldestFirst) {
            if (l.hash() == null) { skipped++; continue; }
            boolean linked = (prev == null && l.prevHash() == null) || (prev != null && prev.equals(l.prevHash()));
            if (!linked || !l.hash().equals(hash(l.prevHash(), l.contractId(), l.versionNo(), l.body(), l.source()))) {
                return new Result(false, checked, skipped, l.versionNo());
            }
            checked++;
            prev = l.hash();
        }
        return new Result(true, checked, skipped, 0);
    }
}
