package za.co.handyflow.platform.collectionsagency.application.internal;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Pure rules for matching trust bank statement credits to the receipts staff recorded. Matching only links records; no money moves. */
public final class CollAgencyBankMatchRules {

    private CollAgencyBankMatchRules() {}

    public record Line(String id, LocalDate date, String description, String reference, BigDecimal amount) {}
    public record Candidate(String id, LocalDate date, BigDecimal amount, String reference) {}
    /** kind is EXACT (amount and reference agree, applied automatically), SUGGESTED (needs a person to confirm) or NONE. */
    public record Match(String kind, String candidateId, String reason) {}

    /** Lower case letters and digits only, so "EFT 1234-A" and "eft1234a" compare equal. */
    public static String norm(String s) {
        return s == null ? "" : s.toLowerCase().replaceAll("[^a-z0-9]", "");
    }

    public static Match match(Line line, List<Candidate> candidates, int toleranceDays) {
        if (line.amount() == null || line.amount().signum() <= 0) return new Match("NONE", null, "Only money received is matched. Payments out are not.");
        List<Candidate> sameAmount = candidates.stream().filter(c -> c.amount().compareTo(line.amount()) == 0).toList();
        if (sameAmount.isEmpty()) return new Match("NONE", null, "No recorded receipt has this amount.");
        String haystack = norm((line.reference() == null ? "" : line.reference()) + " " + (line.description() == null ? "" : line.description()));
        List<Candidate> refHits = sameAmount.stream().filter(c -> {
            String r = norm(c.reference());
            return r.length() >= 4 && haystack.contains(r);
        }).toList();
        if (refHits.size() == 1) return new Match("EXACT", refHits.get(0).id(), "Same amount and the reference " + refHits.get(0).reference() + " appears on the statement.");
        if (refHits.size() > 1) return new Match("NONE", null, "More than one recorded receipt has this amount and a reference found on the statement line.");
        List<Candidate> near = sameAmount.stream().filter(c -> Math.abs(ChronoUnit.DAYS.between(c.date(), line.date())) <= toleranceDays).toList();
        if (near.size() == 1) return new Match("SUGGESTED", near.get(0).id(), "Same amount within " + toleranceDays + " days, but the reference does not appear on the statement.");
        if (near.isEmpty()) return new Match("NONE", null, "A receipt with this amount exists, but not within " + toleranceDays + " days.");
        return new Match("NONE", null, "More than one recorded receipt has this amount within " + toleranceDays + " days.");
    }

    /** Why a person cannot link this line to this receipt, or null. */
    public static String manualProblem(BigDecimal lineAmount, BigDecimal receiptAmount, String lineStatus, boolean receiptAlreadyMatched, boolean receiptReversed, boolean isReceipt) {
        if (!"UNMATCHED".equals(lineStatus)) return "This statement line is already " + lineStatus.toLowerCase() + ".";
        if (!isReceipt) return "Only a debtor receipt can be matched to a statement line.";
        if (receiptReversed) return "This receipt has been reversed.";
        if (receiptAlreadyMatched) return "This receipt is already matched to another statement line.";
        if (lineAmount == null || receiptAmount == null || lineAmount.compareTo(receiptAmount) != 0) {
            return "The amounts differ: the statement says R" + lineAmount + " and the receipt is R" + receiptAmount + ".";
        }
        return null;
    }

    /** A fingerprint per line. Two identical lines in one file get different fingerprints (first, second, ...), so a genuine repeat is kept but re-importing the same file adds nothing. */
    public static List<String> fingerprints(List<Line> lines) {
        Map<String, Integer> seen = new HashMap<>();
        List<String> out = new ArrayList<>();
        for (Line l : lines) {
            String base = l.date() + "|" + l.amount().toPlainString() + "|" + norm(l.reference()) + "|" + norm(l.description());
            int n = seen.merge(base, 1, Integer::sum);
            out.add(sha256(base + "|" + n));
        }
        return out;
    }

    private static String sha256(String s) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public record Summary(BigDecimal ledgerHeld, BigDecimal bankBalance, BigDecimal difference, boolean agrees) {}

    /** The trust balance the ledger says is held for all clients against the balance the bank statement shows. */
    public static Summary summary(BigDecimal ledgerHeld, BigDecimal bankBalance) {
        BigDecimal diff = bankBalance.subtract(ledgerHeld);
        return new Summary(ledgerHeld, bankBalance, diff, diff.signum() == 0);
    }
}
