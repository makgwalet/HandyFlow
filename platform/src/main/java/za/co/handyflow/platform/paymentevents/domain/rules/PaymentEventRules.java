package za.co.handyflow.platform.paymentevents.domain.rules;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Receiving a payment event from any provider (patch 1013). Pure, no Spring, no database. Decides whether a call is genuine (signature and, where
 * the provider sends one, a fresh timestamp), what may be kept of it (the body with card-like numbers and secret-looking fields masked) and what
 * a repeated event ID means. The provider's own notification format is not known here: the company's endpoint says which header holds the signature
 * and which JSON fields hold the event ID, type and payment reference.
 */
public final class PaymentEventRules {
    private PaymentEventRules() {}

    public static final String BODY = "HMAC_SHA256_BODY", TIMESTAMPED = "HMAC_SHA256_TIMESTAMPED";
    public static final Set<String> SCHEMES = Set.of(BODY, TIMESTAMPED);
    public static final int MAX_BODY_CHARS = 262_144;
    public static final long TOLERANCE_SECONDS = 300;
    public static final String TOKEN_PREFIX = "hfpe_", SECRET_PREFIX = "hfps_";

    private static final Pattern TOKEN = Pattern.compile("^hfpe_[A-Za-z0-9_-]{32}$");
    private static final Pattern HEADER = Pattern.compile("^[A-Za-z][A-Za-z0-9-]{1,63}$");
    private static final Pattern PATH = Pattern.compile("^[A-Za-z_][A-Za-z0-9_]*(\\.[A-Za-z_][A-Za-z0-9_]*){0,5}$");
    private static final Pattern PROVIDER = Pattern.compile("^[A-Z][A-Z0-9_]{1,29}$");
    private static final Pattern EVENT_ID = Pattern.compile("^[A-Za-z0-9._:-]{1,100}$");
    private static final Pattern REFERENCE = Pattern.compile("^[A-Za-z0-9._:/ -]{1,100}$");
    private static final Pattern DIGIT_RUN = Pattern.compile("(?<![0-9])(?<!:)(?<!: )[0-9](?:[ -]?[0-9]){12,}(?![0-9])");
    private static final Pattern SECRET_FIELD = Pattern.compile(
            "(\"[^\"]*(?:card|cvv|cvc|pin|password|passwd|secret|token|iban|account_?number|id_?number|passport)[^\"]*\"\\s*:\\s*)(\"[^\"]*\"|[0-9.eE+-]+)",
            Pattern.CASE_INSENSITIVE);

    public enum Check { OK, TOO_LARGE, NO_SIGNATURE, BAD_SIGNATURE, NO_TIMESTAMP, STALE_TIMESTAMP }
    public enum Repeat { DUPLICATE, CONTRADICTORY }

    public static boolean validToken(String t) { return t != null && TOKEN.matcher(t).matches(); }
    public static boolean validHeaderName(String h) { return h != null && HEADER.matcher(h).matches(); }
    public static boolean validPath(String p) { return p != null && PATH.matcher(p).matches(); }
    public static boolean validProvider(String p) { return p != null && PROVIDER.matcher(p).matches(); }
    public static boolean validEventId(String s) { return s != null && EVENT_ID.matcher(s).matches(); }
    public static boolean validReference(String s) { return s != null && REFERENCE.matcher(s).matches() && !s.isBlank(); }

    public static String sha256Hex(String s) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8))); }
        catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException("SHA-256 unavailable", e); }
    }

    /** What the provider signed: the body, or "timestamp.body". */
    public static String signedPayload(String scheme, String timestamp, String body) {
        return TIMESTAMPED.equals(scheme) ? timestamp + "." + body : body;
    }

    public static String sign(String secret, String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.GeneralSecurityException e) { throw new IllegalStateException("HMAC unavailable", e); }
    }

    /** Seconds since 1970 from a header value in seconds or milliseconds; null when it is not a plain number. */
    public static Long epochSeconds(String v) {
        if (v == null || !v.strip().matches("[0-9]{1,13}")) return null;
        long n = Long.parseLong(v.strip());
        return n > 99_999_999_999L ? n / 1000 : n;
    }

    /** Whether a call is genuine. The signature header may be written "sha256=<hex>"; the comparison takes the same time whatever matches. */
    public static Check verify(String scheme, String secret, String signatureHeader, String timestampHeader, String body, long nowEpochSeconds) {
        if (body == null || body.length() > MAX_BODY_CHARS) return Check.TOO_LARGE;
        if (signatureHeader == null || signatureHeader.isBlank()) return Check.NO_SIGNATURE;
        String ts = null;
        if (TIMESTAMPED.equals(scheme)) {
            Long t = epochSeconds(timestampHeader);
            if (t == null) return Check.NO_TIMESTAMP;
            if (Math.abs(nowEpochSeconds - t) > TOLERANCE_SECONDS) return Check.STALE_TIMESTAMP;
            ts = timestampHeader.strip();
        }
        String given = signatureHeader.strip().toLowerCase(Locale.ROOT);
        if (given.startsWith("sha256=")) given = given.substring(7);
        String expected = sign(secret, signedPayload(scheme, ts, body));
        boolean same = MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), given.getBytes(StandardCharsets.UTF_8));
        return same ? Check.OK : Check.BAD_SIGNATURE;
    }

    /**
     * What may be kept of a body: secret-looking fields and long digit runs (card, account and ID numbers) are masked. A bare JSON number is left alone,
     * so a millisecond time stamp survives; a number held in a text value is masked.
     */
    public static String redact(String body) {
        if (body == null) return "";
        Matcher f = SECRET_FIELD.matcher(body);
        String out = f.replaceAll(m -> Matcher.quoteReplacement(m.group(1)) + "\"[masked]\"");
        return DIGIT_RUN.matcher(out).replaceAll("[masked]");
    }

    /** The same event ID again: the same body is a retry; a different body is a contradiction for a person to look at. */
    public static Repeat repeat(String keptSha256, String newSha256) {
        return keptSha256.equals(newSha256) ? Repeat.DUPLICATE : Repeat.CONTRADICTORY;
    }

    // ── managing endpoints and the queue (part 2) ───────────────────────────────────────────────────────────────

    public static final String MANAGE = "PAYMENT_EVENTS_MANAGE", APPROVE = "PAYMENT_EVENTS_APPROVE";
    public static final String PENDING = "PENDING_APPROVAL";
    public static final int MAX_ACTIVE_ENDPOINTS = 20, MIN_NOTE = 10, MAX_NOTE = 500, MAX_LABEL = 100;
    public static final Set<String> HANDLINGS = Set.of("RECEIVED", "MATCHED", "UNMATCHED", "FAILED", "CONTRADICTORY", "DONE", "IGNORED");
    public static final Set<String> NEEDS_ATTENTION = Set.of("UNMATCHED", "FAILED", "CONTRADICTORY");

    public static final int MAX_MATCH_ATTEMPTS = 5, MATCH_BATCH = 200;
    public record MatchDecision(String handling, String module, String note) {}

    /** A module code such as EVENTS: capital letters, digits and underscores, 2 to 40 characters, starting with a letter. */
    public static boolean validModule(String m) { return m != null && m.matches("[A-Z][A-Z0-9_]{1,39}"); }

    /**
     * What to do with an event that is still RECEIVED, given the modules that said the reference is theirs. No reference or no owner: UNMATCHED.
     * Exactly one owner: MATCHED. More than one: UNMATCHED, never a guess.
     */
    public static MatchDecision decide(String reference, java.util.List<String> owners) {
        if (reference == null || reference.isBlank()) return new MatchDecision("UNMATCHED", null, "The event has no payment reference.");
        java.util.List<String> o = owners == null ? java.util.List.of() : owners.stream().distinct().toList();
        if (o.isEmpty()) return new MatchDecision("UNMATCHED", null, "No module recognised the payment reference.");
        if (o.size() > 1) return new MatchDecision("UNMATCHED", null, "More than one module claimed the payment reference; a person must decide.");
        return new MatchDecision("MATCHED", o.get(0), null);
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }

    /** Null when the endpoint settings are fine, otherwise what is wrong. Optional fields may be null or blank. */
    public static String endpointProblem(String provider, String label, String scheme, String signatureHeader, String timestampHeader,
                                         String eventIdPath, String typePath, String referencePath) {
        if (!validProvider(provider)) return "The provider code must be capital letters, digits or underscores, 2 to 30 characters, starting with a letter (for example PAYFAST).";
        if (blank(label) || label.strip().length() > MAX_LABEL || label.chars().anyMatch(Character::isISOControl)) return "Give the endpoint a name of up to " + MAX_LABEL + " characters.";
        if (scheme == null || !SCHEMES.contains(scheme)) return "The signature scheme must be " + BODY + " or " + TIMESTAMPED + ".";
        if (!validHeaderName(signatureHeader)) return "Give the name of the header that carries the signature (letters, digits and dashes).";
        boolean ts = TIMESTAMPED.equals(scheme);
        if (ts && !validHeaderName(timestampHeader)) return "This scheme needs the name of the header that carries the time.";
        if (!ts && !blank(timestampHeader)) return "A time header is only used with " + TIMESTAMPED + ".";
        if (ts && timestampHeader.equalsIgnoreCase(signatureHeader)) return "The time header and the signature header must be different.";
        if (!validPath(eventIdPath)) return "Give the JSON field that holds the provider's event ID, like data.id (up to 6 parts).";
        if (!blank(typePath) && !validPath(typePath)) return "The event type field must be a JSON path like type or data.type.";
        if (!blank(referencePath) && !validPath(referencePath)) return "The payment reference field must be a JSON path like data.reference.";
        return null;
    }

    public static String blankToNull(String s) { return blank(s) ? null : s.strip(); }

    /** Null when an event may be closed with this outcome and note. Only an event that is not already closed can be closed. */
    public static String resolveProblem(String currentHandling, String outcome, String note) {
        if (!"DONE".equals(outcome) && !"IGNORED".equals(outcome)) return "Close an event as DONE (handled by hand) or IGNORED.";
        if ("DONE".equals(currentHandling) || "IGNORED".equals(currentHandling)) return "This event has already been closed.";
        String n = note == null ? "" : note.strip();
        if (n.length() < MIN_NOTE) return "Say what was done, in at least " + MIN_NOTE + " characters.";
        if (n.length() > MAX_NOTE) return "The note can be at most " + MAX_NOTE + " characters.";
        if (n.matches(".*[0-9]{13}.*")) return "Do not type ID, card or account numbers in the note.";
        return null;
    }

    /** The approver must be someone other than the person who asked for the endpoint or the new secret. */
    public static String approvalProblem(java.util.UUID requester, java.util.UUID approver) {
        if (approver == null) return "Your user could not be identified.";
        if (requester != null && requester.equals(approver)) return "A second person must approve this; you asked for it.";
        return null;
    }

    public static boolean validHandling(String h) { return h != null && HANDLINGS.contains(h); }

    /** A new callback token: hfpe_ and 32 characters, from 24 random bytes. */
    public static String newToken(java.security.SecureRandom r) {
        byte[] b = new byte[24]; r.nextBytes(b);
        return TOKEN_PREFIX + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    /** A new signing secret: hfps_ and 43 characters, from 32 random bytes. */
    public static String newSecret(java.security.SecureRandom r) {
        byte[] b = new byte[32]; r.nextBytes(b);
        return SECRET_PREFIX + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    // ── Field mapping and the proposed outcome (patch 1020) ─────────────────────────────────────────────

    public static final int MAX_VALUES = 10, MAX_VALUE_LEN = 40, MAX_VALUES_CHARS = 200;

    /** The status words in a list such as "COMPLETE, PAID", capitals ignored, in order. Null or blank gives none. */
    public static java.util.List<String> values(String list) {
        if (blank(list)) return java.util.List.of();
        return java.util.Arrays.stream(list.split(",")).map(String::strip).filter(v -> !v.isEmpty()).map(v -> v.toUpperCase(java.util.Locale.ROOT)).distinct().toList();
    }

    /** Null when the mapping can be saved. A status field needs at least one paid word; the three lists must not share a word. */
    public static String mappingProblem(String statusPath, String amountPath, String paid, String failed, String refund) {
        if (!blank(statusPath) && !validPath(statusPath)) return "The status field must be a JSON path like data.status.";
        if (!blank(amountPath) && !validPath(amountPath)) return "The amount field must be a JSON path like data.amount.";
        java.util.List<java.util.List<String>> lists = java.util.List.of(values(paid), values(failed), values(refund));
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (String l : new String[]{paid, failed, refund}) {
            if (l != null && l.length() > MAX_VALUES_CHARS) return "Each list of status words can be at most " + MAX_VALUES_CHARS + " characters.";
        }
        for (java.util.List<String> l : lists) {
            if (l.size() > MAX_VALUES) return "Give at most " + MAX_VALUES + " status words in each list.";
            for (String v : l) {
                if (v.length() > MAX_VALUE_LEN || !v.matches("[A-Z0-9_.\\- ]+")) return "A status word can use letters, digits, spaces, dots, dashes and underscores, up to " + MAX_VALUE_LEN + " characters.";
                if (!seen.add(v)) return "The status word " + v + " is in more than one list.";
            }
        }
        if (blank(statusPath) && (!lists.get(0).isEmpty() || !lists.get(1).isEmpty() || !lists.get(2).isEmpty())) return "Give the status field the words belong to.";
        if (!blank(statusPath) && lists.get(0).isEmpty()) return "Say which status word means paid.";
        return null;
    }

    public record Proposal(String kind, String text, java.math.BigDecimal amount) { public Proposal(String kind, String text) { this(kind, text, null); } }

    private static String rand(java.math.BigDecimal a) { return String.format(java.util.Locale.ENGLISH, "R%,.2f", a); }

    /**
     * What a matched notification WOULD mean for the payment, in words, for a person to read. Nothing is applied from this, and the module that owns the
     * payment decides when it is. A refund or reversal is only ever left to a person. {@code state} and {@code amountDue} come from the owning module
     * (null state: it could not find the payment).
     */
    public static Proposal propose(String statusValue, String amountText, boolean cents, String paid, String failed, String refund, String state, java.math.BigDecimal amountDue) {
        String sv = statusValue == null ? "" : statusValue.strip().toUpperCase(java.util.Locale.ROOT);
        boolean isPaid = values(paid).contains(sv), isFailed = values(failed).contains(sv), isRefund = values(refund).contains(sv);
        if (sv.isEmpty() || !(isPaid || isFailed || isRefund))
            return new Proposal("UNCLEAR", "The status in this notification is not one of the words you listed as paid, failed or refund, so there is nothing to propose.");
        if (isRefund) return new Proposal("REFUND", "This is a refund or reversal. A person deals with it; HandyFlow does nothing with it on its own.");
        if (state == null) return new Proposal("UNCLEAR", "The payment this refers to could not be found, so there is nothing to propose.");
        if (isFailed) return "PENDING".equals(state)
                ? new Proposal("FAILED", "The payment failed. Once applied, the payment would be marked failed.")
                : new Proposal("NONE", "The payment is already " + state.toLowerCase(java.util.Locale.ROOT).replace('_', ' ') + "; nothing would change.");
        java.math.BigDecimal got = amount(amountText, cents);
        if (got == null) return new Proposal("UNCLEAR", "The amount in this notification could not be read, so there is nothing to propose.");
        if ("PAID".equals(state)) return new Proposal("NONE", "The payment is already paid; this looks like a repeat and nothing would change.");
        if ("REQUIRES_REFUND".equals(state)) return new Proposal("NONE", "The payment is already waiting for a refund decision.");
        if (!"PENDING".equals(state)) return new Proposal("REVIEW", "The payment is " + state.toLowerCase(java.util.Locale.ROOT) + " but money arrived (" + rand(got) + "). A late payment would be flagged for a refund decision.");
        if (amountDue == null || got.compareTo(amountDue) != 0)
            return new Proposal("REVIEW", "The amount differs: " + rand(got) + " received" + (amountDue == null ? "" : ", " + rand(amountDue) + " due") + ". The ticket would not be issued and a refund decision would be flagged.");
        return new Proposal("PAID", rand(got) + " received, as due. Once applied, the payment would be marked paid.", got);
    }

    /** Why a matched event cannot be applied, or null. Only a proposal to mark a waiting payment as paid can be; a refund, reversal or anything unclear stays with a person. */
    public static String applyProblem(String handling, String matchedModule, String proposalKind, boolean hasBody) {
        if (!"MATCHED".equals(handling)) return "Only a matched event that is still open can be applied.";
        if (matchedModule == null || matchedModule.isBlank()) return "No module has claimed this payment.";
        if (!hasBody) return "The stored notification was cleared, so it can no longer be applied.";
        if (!"PAID".equals(proposalKind)) return "Only a notification that would mark a waiting payment as paid can be applied. Refunds, reversals and anything unclear stay with a person.";
        return null;
    }

    /** The amount in rands, or null when it is missing or not a plain positive number. */
    public static java.math.BigDecimal amount(String text, boolean cents) {
        if (blank(text) || !text.strip().matches("[0-9]{1,12}(\\.[0-9]{1,4})?")) return null;
        java.math.BigDecimal a = new java.math.BigDecimal(text.strip());
        if (cents) a = a.movePointLeft(2);
        a = a.setScale(2, java.math.RoundingMode.HALF_UP);
        return a.signum() > 0 ? a : null;
    }

    // ── Clearing old stored bodies (patch 1021) ─────────────────────────────────────────────────────────

    public static final int MIN_RETENTION_DAYS = 30, MAX_RETENTION_DAYS = 3650, RETENTION_BATCH = 500;

    /** Null when the number of days can be used. A very small number is refused so a typo cannot wipe recent bodies. */
    public static String retentionProblem(int days) {
        if (days < MIN_RETENTION_DAYS) return "Keep stored bodies for at least " + MIN_RETENTION_DAYS + " days.";
        if (days > MAX_RETENTION_DAYS) return "Keep stored bodies for at most " + MAX_RETENTION_DAYS + " days.";
        return null;
    }

    /** Events closed before this moment may have their body text cleared. */
    public static java.time.Instant retentionCutoff(java.time.Instant now, int days) { return now.minus(java.time.Duration.ofDays(days)); }
}
