package za.co.handyflow.platform.pos.application.internal;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * G1: the rules of gift cards and store credit (decision OD-11), pure: no Spring, no database, nothing wired to a table, route or screen yet.
 * <ul>
 *   <li>A card's balance is the sum of its entries. Entries are only ever added.</li>
 *   <li>A card is spendable only when ACTIVE and not past its expiry. A redemption may be any amount up to the balance; the balance never goes negative.</li>
 *   <li>Every entry carries an idempotency key, so a retry cannot spend, return or expire twice.</li>
 *   <li>Cancelling or adjusting needs a reason; an adjustment needs a second person and cannot take a balance below zero.</li>
 *   <li>The code is a bearer secret: unguessable, never stored, only its keyed hash and last four; failed lookups lock the card.</li>
 * </ul>
 * Nothing here decides the accounting. Expiry, the treatment of unused balances and the limits are the owner's settings, passed in.
 */
final class PosCardRules {

    private PosCardRules() {}

    // Kinds
    static final String GIFT_CARD = "GIFT_CARD", STORE_CREDIT = "STORE_CREDIT";
    // Card status
    static final String PENDING = "PENDING", ACTIVE = "ACTIVE", CANCELLED = "CANCELLED", EXPIRED = "EXPIRED";
    // Entry types
    static final String ISSUE = "ISSUE", ACTIVATE = "ACTIVATE", REDEEM = "REDEEM", RETURN_TO_CARD = "RETURN_TO_CARD",
            ADJUST = "ADJUST", EXPIRE = "EXPIRE", CANCEL = "CANCEL";

    static final Set<String> KINDS = Set.of(GIFT_CARD, STORE_CREDIT);
    static final Set<String> ENTRY_TYPES = Set.of(ISSUE, ACTIVATE, REDEEM, RETURN_TO_CARD, ADJUST, EXPIRE, CANCEL);

    /** One line in a card's ledger. {@code amount} is signed: money onto the card is positive, money off it is negative. */
    record Entry(String type, BigDecimal amount, String key) {}

    private static final BigDecimal ZERO = BigDecimal.ZERO;

    // ── Balance and idempotency ───────────────────────────────────────────────

    /** The balance of a card: the sum of all its entries. */
    static BigDecimal balance(List<Entry> entries) {
        BigDecimal b = ZERO;
        for (Entry e : entries) b = b.add(e.amount());
        return b;
    }

    /** The key that makes a step happen once, for example the same sale redeeming against the same card. */
    static String key(String type, UUID reference, UUID cardId) { return type + ":" + reference + ":" + cardId; }

    /** True when an entry with this key is already in the ledger, so the step is a retry and must not be added again. */
    static boolean alreadyDone(List<Entry> entries, String key) {
        return entries.stream().anyMatch(e -> e.key().equals(key));
    }

    // ── Issue ─────────────────────────────────────────────────────────────────

    /**
     * Null when a card may be issued. Store credit belongs to a customer. {@code maxSingle} and {@code maxDaily} are the owner's limits (null means none);
     * {@code issuedToday} is the total already issued today.
     */
    static String issueProblem(String kind, BigDecimal faceValue, UUID customerId, BigDecimal maxSingle, BigDecimal maxDaily, BigDecimal issuedToday) {
        if (kind == null || !KINDS.contains(kind)) return "Choose gift card or store credit";
        if (faceValue == null || faceValue.signum() <= 0) return "The value must be more than zero";
        if (faceValue.scale() > 2 && faceValue.stripTrailingZeros().scale() > 2) return "The value cannot have more than two decimals";
        if (STORE_CREDIT.equals(kind) && customerId == null) return "Store credit belongs to a customer; choose one";
        if (maxSingle != null && faceValue.compareTo(maxSingle) > 0) return "That is more than the most one card may hold";
        if (maxDaily != null && issuedToday != null && issuedToday.add(faceValue).compareTo(maxDaily) > 0) return "That would take today's issued value over the daily limit";
        return null;
    }

    /** The ISSUE entry: the face value goes onto the card, which is not spendable until ACTIVATE. */
    static Entry issue(BigDecimal faceValue, UUID source, UUID cardId) { return new Entry(ISSUE, faceValue, key(ISSUE, source, cardId)); }

    // ── Spend ─────────────────────────────────────────────────────────────────

    /** Null when the card may be spent now. A card past its expiry is not spendable even before the expiry entry has been written. */
    static String spendableProblem(String status, Instant expiresAt, Instant now) {
        if (PENDING.equals(status)) return "This card has not been activated";
        if (CANCELLED.equals(status)) return "This card has been cancelled";
        if (EXPIRED.equals(status)) return "This card has expired";
        if (!ACTIVE.equals(status)) return "This card cannot be used";
        if (expiresAt != null && !now.isBefore(expiresAt)) return "This card has expired";
        return null;
    }

    /** Null when {@code amount} may be taken from the card now. Partial use is allowed; above the balance is refused. */
    static String redeemProblem(String status, Instant expiresAt, Instant now, BigDecimal balance, BigDecimal amount) {
        String p = spendableProblem(status, expiresAt, now);
        if (p != null) return p;
        if (amount == null || amount.signum() <= 0) return "The amount must be more than zero";
        if (amount.compareTo(balance) > 0) return "The card holds " + balance.toPlainString() + ", which is less than that";
        return null;
    }

    static Entry redeem(BigDecimal amount, UUID sale, UUID cardId) { return new Entry(REDEEM, amount.negate(), key(REDEEM, sale, cardId)); }

    // ── Refund to card ────────────────────────────────────────────────────────

    /**
     * Null when {@code amount} may go back onto the card. Only what the sale took from this card, less what has already gone back, may return;
     * a cancelled or expired card takes nothing (the amount goes to store credit instead).
     */
    static String returnProblem(String status, BigDecimal redeemedBySale, BigDecimal alreadyReturned, BigDecimal amount) {
        if (CANCELLED.equals(status) || EXPIRED.equals(status)) return "This card can no longer take money back. Give store credit instead.";
        if (amount == null || amount.signum() <= 0) return "The amount must be more than zero";
        BigDecimal room = redeemedBySale.subtract(alreadyReturned);
        if (amount.compareTo(room) > 0) return "Only " + room.max(ZERO).toPlainString() + " of this sale can go back to the card";
        return null;
    }

    static Entry returnToCard(BigDecimal amount, UUID refund, UUID cardId) { return new Entry(RETURN_TO_CARD, amount, key(RETURN_TO_CARD, refund, cardId)); }

    // ── Cancel, expire, adjust ────────────────────────────────────────────────

    /** Null when a manager may cancel. A reason is required; a card already cancelled or expired is left alone. */
    static String cancelProblem(String status, String reason) {
        if (CANCELLED.equals(status)) return "This card is already cancelled";
        if (EXPIRED.equals(status)) return "This card has already expired";
        if (reason == null || reason.isBlank()) return "Say why the card is being cancelled";
        return null;
    }

    /** The CANCEL entry takes off whatever remains, so the balance reads zero and the amount is reported as cancelled, not lost. */
    static Entry cancel(BigDecimal balance, UUID card) { return new Entry(CANCEL, balance.negate(), key(CANCEL, card, card)); }

    /** True when an ACTIVE card has reached its expiry and has not been expired yet. Without an expiry nothing ever expires. */
    static boolean dueToExpire(String status, Instant expiresAt, Instant now) {
        return ACTIVE.equals(status) && expiresAt != null && !now.isBefore(expiresAt);
    }

    static Entry expire(BigDecimal balance, UUID card) { return new Entry(EXPIRE, balance.negate(), key(EXPIRE, card, card)); }

    /**
     * Null when a manual adjustment may be made. It needs a reason and a different person to approve it, and cannot take the balance below zero.
     * A change of zero is not an adjustment.
     */
    static String adjustProblem(BigDecimal change, BigDecimal balance, String reason, UUID requester, UUID approver) {
        if (change == null || change.signum() == 0) return "The change must not be zero";
        if (reason == null || reason.isBlank()) return "Say why the balance is being adjusted";
        if (approver == null || approver.equals(requester)) return "Someone else must approve a balance adjustment";
        if (balance.add(change).signum() < 0) return "That would take the balance below zero";
        return null;
    }

    // ── The code ──────────────────────────────────────────────────────────────

    /** Crockford base 32: no I, L, O or U, so a code read aloud or from a slip is hard to get wrong. */
    private static final String ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ";

    /**
     * A new code: "GC-" and three groups of four, for example GC-7K2M-Q9XD-4T8B (60 bits). The "GC-" and the groups keep any run of digits
     * short of the 13 to 19 digits the card-number guard looks for, so a code is never mistaken for a card number.
     */
    static String generateCode(SecureRandom random) {
        StringBuilder sb = new StringBuilder("GC");
        for (int i = 0; i < 12; i++) {
            if (i % 4 == 0) sb.append('-');
            sb.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return sb.toString();
    }

    /** Upper case, with spaces and dashes removed and the Crockford look-alikes read as the digits they stand for: "gc 7k2m-q9xd 4t8b" and "GC7K2MQ9XD4T8B" are the same code. */
    static String normalise(String code) {
        if (code == null) return "";
        String s = code.toUpperCase(Locale.ROOT).replaceAll("[\\s-]", "");
        return s.replace('O', '0').replace('I', '1').replace('L', '1');
    }

    static boolean wellFormed(String code) {
        String n = normalise(code);
        if (n.length() != 14 || !n.startsWith("GC")) return false;
        for (int i = 2; i < n.length(); i++) if (ALPHABET.indexOf(n.charAt(i)) < 0) return false;
        return true;
    }

    /** What is kept instead of the code: a keyed hash of the normalised code. Without the secret a copy of the table cannot be used to spend. */
    static String hash(String code, byte[] secret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(normalise(code).getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException("Could not hash the code", e);
        }
    }

    /** The only part of a code that is ever shown or stored in the clear: the last four. */
    static String lastFour(String code) {
        String n = normalise(code);
        return n.length() < 4 ? "" : n.substring(n.length() - 4);
    }

    /** What a screen or slip shows: GC-••••-••••-7K2M style, never the full code. */
    static String mask(String lastFour) { return "GC-••••-••••-" + (lastFour == null ? "" : lastFour); }

    // ── Failed lookups ────────────────────────────────────────────────────────

    /** The card's lookup state after a miss. {@code lockedUntil} is null while the card is not locked. */
    record LookupState(int failures, Instant lockedUntil) {}

    /** True when a lookup may be tried now. */
    static boolean lookupAllowed(Instant lockedUntil, Instant now) { return lockedUntil == null || !now.isBefore(lockedUntil); }

    /**
     * The state after a wrong code. {@code maxFailures} and {@code lockFor} are the owner's numbers (there is no default here). Reaching the limit
     * locks the card and starts the count again, so a lock is for a period, not for ever.
     */
    static LookupState afterMiss(LookupState s, int maxFailures, Duration lockFor, Instant now) {
        int failures = s.failures() + 1;
        if (failures >= maxFailures) return new LookupState(0, now.plus(lockFor));
        return new LookupState(failures, s.lockedUntil());
    }

    /** A successful lookup clears the failures. */
    static LookupState afterHit() { return new LookupState(0, null); }

    // ── Settings ──────────────────────────────────────────────────────────────

    /**
     * Null when these card settings may be saved. Turning cards on needs the owner's lock numbers (no default exists); the limits and the expiry period are
     * optional, and when given must be sensible.
     */
    /** POS-7 (B11): a prepaid card stays valid for at least three years (Consumer Protection Act s63). */
    static final int MIN_EXPIRY_MONTHS = 36;

    /** The months a new card really gets: a setting saved before the minimum existed is lifted to it. Null stays "never expires". */
    static Integer effectiveExpiryMonths(Integer configured) {
        return configured == null ? null : Math.max(configured, MIN_EXPIRY_MONTHS);
    }

    static String settingsProblem(boolean enabled, Integer lockFailures, Integer lockMinutes, BigDecimal maxSingle, BigDecimal maxDaily, Integer expiryMonths) {
        if (lockFailures != null && lockFailures < 1) return "The number of wrong codes before a lock must be at least 1";
        if (lockMinutes != null && lockMinutes < 1) return "The lock period must be at least 1 minute";
        if (maxSingle != null && maxSingle.signum() <= 0) return "The most one card may hold must be more than zero";
        if (maxDaily != null && maxDaily.signum() <= 0) return "The daily limit must be more than zero";
        if (maxSingle != null && maxDaily != null && maxSingle.compareTo(maxDaily) > 0) return "The most one card may hold cannot be above the daily limit";
        if (expiryMonths != null && (expiryMonths < MIN_EXPIRY_MONTHS || expiryMonths > 120)) {
            return "The expiry period must be between " + MIN_EXPIRY_MONTHS + " and 120 months. The Consumer Protection Act keeps a gift card valid for three years";
        }
        if (enabled && (lockFailures == null || lockMinutes == null)) return "Set how many wrong codes lock lookups, and for how long, before turning gift cards on";
        return null;
    }

    // ── Selling a card (G3b) ──────────────────────────────────────────────────

    static final Set<String> SALE_METHODS = Set.of("CASH", "CARD", "EFT");

    /**
     * Null when a card sale's payment is acceptable. Cash must cover the value. A card or EFT payment needs the approval or reference from the machine
     * or bank (so the sale can be traced), and that reference must not look like a card number. Account and voucher payments cannot buy a card:
     * stored value must not be bought with a promise or with another unchecked instrument.
     */
    static String saleProblem(String method, BigDecimal amount, BigDecimal tendered, String reference) {
        if (method == null || !SALE_METHODS.contains(method)) return "A card can be paid for in cash, by card or by EFT";
        if (amount == null || amount.signum() <= 0) return "The amount must be more than zero";
        if ("CASH".equals(method)) {
            if (tendered == null || tendered.compareTo(amount) < 0) return "The cash handed over is less than the card's value";
            return null;
        }
        if (reference == null || reference.isBlank()) return "Enter the approval or reference from the card machine or bank";
        if (PosSaleRules.looksLikeCardNumber(reference)) return PosSaleRules.CARD_NUMBER_MESSAGE;
        return null;
    }

    /** Change to give back on a cash sale. */
    static BigDecimal change(String method, BigDecimal amount, BigDecimal tendered) {
        return "CASH".equals(method) && tendered != null ? tendered.subtract(amount).max(ZERO) : ZERO;
    }

    // ── Giving a card sale's money back (G4b) ─────────────────────────────────

    /** What one card can still take back for a sale: what the sale took from it, less what has already gone back. */
    record Share(UUID cardId, BigDecimal remaining) {}
    record Part(UUID cardId, BigDecimal amount) {}
    /** How an amount is spread over the cards. {@code leftover} is what the cards cannot take (more than the sale took from them). */
    record Allocation(List<Part> parts, BigDecimal leftover) {}

    /** Spreads {@code amount} over the cards in order, each up to its remaining share. Never gives a card more than it paid. */
    static Allocation allocateReturn(List<Share> shares, BigDecimal amount) {
        List<Part> parts = new java.util.ArrayList<>();
        BigDecimal left = amount;
        for (Share s : shares) {
            if (left.signum() <= 0) break;
            BigDecimal give = s.remaining().max(ZERO).min(left);
            if (give.signum() > 0) { parts.add(new Part(s.cardId(), give)); left = left.subtract(give); }
        }
        return new Allocation(parts, left.max(ZERO));
    }

    /** Null when money may go back on this card now. A cancelled or expired card, or one past its expiry date, takes nothing. */
    static String returnableProblem(String status, Instant expiresAt, Instant now) {
        if (CANCELLED.equals(status) || EXPIRED.equals(status)) return "This card can no longer take money back";
        if (dueToExpire(status, expiresAt, now)) return "This card has expired and can no longer take money back";
        return null;
    }

    // ── Store credit from a refund (G5) ───────────────────────────────────────

    /**
     * Null when store credit may be issued for this transaction. It must be a completed refund that was given as STORE_CREDIT, for a customer, for more than
     * nothing. (Whether it was already issued is checked against the cards themselves.)
     */
    static String storeCreditProblem(boolean isRefund, boolean completed, String refundMethod, UUID customerId, BigDecimal amount) {
        if (!isRefund) return "Store credit can only be issued for a refund";
        if (!completed) return "That refund is not completed";
        if (!"STORE_CREDIT".equals(refundMethod)) return "That refund was not given as store credit";
        if (customerId == null) return "Store credit belongs to a customer; that sale had none";
        if (amount == null || amount.signum() <= 0) return "There is nothing to give as store credit";
        return null;
    }

    // ── Re-issue and the liability proof (G6) ─────────────────────────────────

    /** Null when a card may be replaced. It must be active and in date with something on it, and a reason is needed. */
    static String reissueProblem(String status, Instant expiresAt, Instant now, BigDecimal balance, String reason) {
        if (!ACTIVE.equals(status)) return "Only an active card can be replaced";
        if (expiresAt != null && !now.isBefore(expiresAt)) return "This card has expired and cannot be replaced";
        if (balance == null || balance.signum() <= 0) return "There is nothing left on this card to move";
        if (reason == null || reason.isBlank()) return "Say why the card is being replaced";
        return null;
    }

    /**
     * The proof: everything that went on to cards, less everything that came off, must equal what the cards hold now. Entries are signed (redeem, expire
     * and cancel are negative), so the entries simply add up. Returns the difference, which must be zero.
     */
    static BigDecimal reconcileDifference(java.util.Map<String, BigDecimal> sumByType, BigDecimal sumOfBalances) {
        BigDecimal entries = ZERO;
        for (BigDecimal v : sumByType.values()) entries = entries.add(v == null ? ZERO : v);
        return entries.subtract(sumOfBalances == null ? ZERO : sumOfBalances);
    }

    /** The last four characters of a masked code, for the audit trail. */
    static String lastFourOfMask(String masked) { return masked == null || masked.length() < 4 ? "" : masked.substring(masked.length() - 4); }

    // ── Manual adjustment by two people (G7) ──────────────────────────────────

    static final String ADJ_PENDING = "PENDING", ADJ_APPROVED = "APPROVED", ADJ_REJECTED = "REJECTED";

    /**
     * Null when an adjustment may be asked for. Only an ACTIVE card can be adjusted; the change is a non-zero amount in whole cents; a reason is needed
     * (at most 200 characters); an increase may not be more than the single-issue limit when one is set; and the balance cannot end below zero.
     */
    static String adjustRequestProblem(BigDecimal change, BigDecimal balance, String cardStatus, String reason, BigDecimal maxSingle) {
        if (!ACTIVE.equals(cardStatus)) return "Only an active card can be adjusted";
        if (change == null || change.signum() == 0) return "The change must not be zero";
        if (change.scale() > 2 && change.stripTrailingZeros().scale() > 2) return "The change can have at most two decimals";
        if (reason == null || reason.isBlank()) return "Say why the balance is being adjusted";
        if (reason.trim().length() > 200) return "The reason can be at most 200 characters";
        if (change.signum() > 0 && maxSingle != null && change.compareTo(maxSingle) > 0) return "That is more than the most one card change may add (" + maxSingle.toPlainString() + ")";
        if (balance.add(change).signum() < 0) return "That would take the balance below zero";
        return null;
    }

    /** Null when this person may decide this request: it must still be pending and they must not be the one who asked. */
    static String decideProblem(String status, UUID requester, UUID decider) {
        if (!ADJ_PENDING.equals(status)) return "That request has already been decided";
        if (decider == null || decider.equals(requester)) return "Someone else must approve a balance adjustment";
        return null;
    }

    /** The key that makes one approved request move the balance once. */
    static String adjustKey(UUID adjustmentId) { return ADJUST + ":" + adjustmentId; }
}
