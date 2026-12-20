package za.co.handyflow.platform.pos.application.internal;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.pos.domain.model.PosCard;
import za.co.handyflow.platform.pos.domain.model.PosCardEntry;
import za.co.handyflow.platform.pos.domain.model.PosCardSettings;
import za.co.handyflow.platform.pos.domain.repository.PosCardEntryRepository;
import za.co.handyflow.platform.pos.domain.repository.PosCardRepository;
import za.co.handyflow.platform.pos.domain.repository.PosCardSettingsRepository;
import za.co.handyflow.platform.pos.dto.PosCardDtos.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Gift cards and store credit (G3, decision OD-11): issue, activate, cancel, look up. Off until the owner turns it on and the platform has a code secret.
 * The rules are in {@link PosCardRules}. A code is shown once, at issue; only its keyed hash and last four are kept; no code, hash or secret is ever put in
 * an audit row, a log line or an error message. Nothing here touches revenue, VAT or the ledger: selling a card (G3b) and redeeming one (G4) come later.
 */
@Service
public class PosCardService {

    private static final ZoneId ZONE_SA = ZoneId.of("Africa/Johannesburg");
    private static final String NOT_ON = "Gift cards are not turned on for this business";
    /** One message for every kind of miss, so a caller learns nothing about why a code failed. */
    static final String NO_MATCH = "No card matches that code";

    private final PosCardRepository cards;
    private final PosCardEntryRepository entries;
    private final PosCardSettingsRepository settingsRepo;
    private final AuditTrailFacade trail;
    private final byte[] secret;
    private final SecureRandom random = new SecureRandom();
    /** Misses per business and person. A miss matches no card, so the lock is on the caller, not the card. Held in memory: it resets on restart and is per server. */
    private final Map<String, PosCardRules.LookupState> misses = new ConcurrentHashMap<>();

    public PosCardService(PosCardRepository cards, PosCardEntryRepository entries, PosCardSettingsRepository settingsRepo, AuditTrailFacade trail,
                          @Value("${handyflow.pos.card-code-secret:}") String secret) {
        this.cards = cards; this.entries = entries; this.settingsRepo = settingsRepo; this.trail = trail;
        this.secret = secret == null || secret.isBlank() ? null : secret.getBytes(StandardCharsets.UTF_8);
    }

    // ── Settings ──────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Settings settings(TenantId tenantId) {
        PosCardSettings s = settingsRepo.findOne(tenantId).orElse(null);
        return s == null ? new Settings(false, null, null, null, null, null)
                : new Settings(s.isEnabled(), s.getLockFailures(), s.getLockMinutes(), s.getMaxSingle(), s.getMaxDaily(), s.getExpiryMonths());
    }

    @Transactional
    public Settings updateSettings(TenantId tenantId, Settings req, UUID userId) {
        String why = PosCardRules.settingsProblem(req.enabled(), req.lockFailures(), req.lockMinutes(), req.maxSingle(), req.maxDaily(), req.expiryMonths());
        if (why != null) throw new HandyFlowException(why, HttpStatus.BAD_REQUEST, "CARD_SETTINGS");
        if (req.enabled() && secret == null) {
            throw new HandyFlowException("Gift cards need a code secret set on the server before they can be turned on", HttpStatus.CONFLICT, "CARD_SECRET_MISSING");
        }
        PosCardSettings s = settingsRepo.findOne(tenantId).orElseGet(() -> PosCardSettings.off(tenantId));
        s.apply(req.enabled(), req.lockFailures(), req.lockMinutes(), req.maxSingle(), req.maxDaily(), req.expiryMonths(), userId);
        settingsRepo.save(s);
        trail.record(tenantId, "POS_CARD_SETTINGS", "POS_CARD_SETTINGS", tenantId.getValue(), null, audit(
                "enabled", req.enabled(), "lockFailures", req.lockFailures(), "lockMinutes", req.lockMinutes(),
                "maxSingle", req.maxSingle(), "maxDaily", req.maxDaily(), "expiryMonths", req.expiryMonths()));
        return settings(tenantId);
    }

    // ── Issue, activate, cancel ───────────────────────────────────────────────

    /**
     * Makes a PENDING card with its ISSUE entry. The caller (the sale in G3b, a refund in G5) decides why money is owed; this does not. The returned code is
     * the only time the whole code is available. A pending card cannot be spent.
     */
    @Transactional
    public Issued issue(TenantId tenantId, String kind, BigDecimal faceValue, UUID customerId, UUID saleId, UUID refundId, UUID userId, String userName) {
        Settings st = requireOn(tenantId);
        Instant now = Instant.now();
        BigDecimal today = cards.issuedSince(tenantId, startOfDay(now));
        String why = PosCardRules.issueProblem(kind, faceValue, customerId, st.maxSingle(), st.maxDaily(), today);
        if (why != null) throw new HandyFlowException(why, HttpStatus.BAD_REQUEST, "CARD_ISSUE");
        Instant expires = st.expiryMonths() == null ? null : ZonedDateTime.ofInstant(now, ZONE_SA).plusMonths(PosCardRules.effectiveExpiryMonths(st.expiryMonths())).toInstant();

        return mint(tenantId, kind, faceValue, customerId, saleId, refundId, expires, userId, userName, now);
    }

    /** Makes the card, its ISSUE entry and its balance. Shared by a new issue and a re-issue; the caller has already checked the rules. */
    private Issued mint(TenantId tenantId, String kind, BigDecimal faceValue, UUID customerId, UUID saleId, UUID refundId, Instant expires,
                        UUID userId, String userName, Instant now) {
        String code = null; PosCard card = null;
        for (int attempt = 0; attempt < 3 && card == null; attempt++) {                        // a hash clash is astronomically unlikely; retry rather than fail
            String candidate = PosCardRules.generateCode(random);
            String hash = PosCardRules.hash(candidate, secret);
            if (cards.findByHash(tenantId, hash).isEmpty()) {
                code = candidate;
                card = cards.saveAndFlush(PosCard.create(tenantId, kind, hash, PosCardRules.lastFour(candidate), faceValue, customerId, saleId, refundId, expires, userId, userName));
            }
        }
        if (card == null) throw new HandyFlowException("Could not make a card code. Try again.", HttpStatus.CONFLICT, "CARD_CODE");

        UUID source = saleId != null ? saleId : refundId != null ? refundId : card.getId();
        PosCardRules.Entry issue = PosCardRules.issue(faceValue, source, card.getId());
        entries.save(PosCardEntry.create(tenantId, card.getId(), issue.type(), issue.amount(), source, null, userId, userName, null, issue.key()));
        if (cards.moveBalance(tenantId, card.getId(), BigDecimal.ZERO, faceValue) != 1) {
            throw new HandyFlowException("The card could not be set up", HttpStatus.CONFLICT, "CARD_BALANCE");
        }
        trail.record(tenantId, "POS_CARD_ISSUED", "POS_CARD", card.getId(), null, audit(
                "kind", kind, "faceValue", faceValue, "lastFour", card.getLastFour(), "customerId", customerId, "saleId", saleId, "refundId", refundId, "expiresAt", expires));
        return new Issued(view(cards.findOne(tenantId, card.getId()).orElseThrow(), now), code);
    }

    /**
     * Expiry run. Writes an EXPIRE entry for each active card that has reached its expiry, taking off whatever balance it still held, and marks it
     * expired. It runs only when someone asks: what happens to unused balances in the books is the accountant's call (Q16), not something to do silently.
     * A card that is spent or cancelled meanwhile is skipped.
     */
    @Transactional
    public ExpiryResult runExpiry(TenantId tenantId, UUID userId, String userName) {
        requireOn(tenantId);
        Instant now = Instant.now();
        int count = 0; BigDecimal total = BigDecimal.ZERO;
        for (PosCard due : cards.findDueToExpire(tenantId, now)) {
            PosCard c = lock(tenantId, due.getId());
            if (!PosCardRules.dueToExpire(c.getStatus(), c.getExpiresAt(), now)) continue;
            BigDecimal left = c.getBalance();
            PosCardRules.Entry e = PosCardRules.expire(left, c.getId());
            if (entries.findByKey(tenantId, e.key()).isPresent()) continue;
            entries.save(PosCardEntry.create(tenantId, c.getId(), e.type(), e.amount(), c.getId(), "Expired", userId, userName, null, e.key()));
            if (cards.expire(tenantId, c.getId()) != 1) continue;
            trail.record(tenantId, "POS_CARD_EXPIRED", "POS_CARD", c.getId(), null, audit("lastFour", c.getLastFour(), "expiredAmount", left));
            count++; total = total.add(left);
        }
        return new ExpiryResult(count, total);
    }

    /**
     * Replaces a lost or damaged card: the old one is cancelled (its balance taken off) and a new one is made for the same balance, same kind, same
     * customer and the SAME expiry (a replacement does not extend the value's life). No new money is created: the liability moves from one card to the
     * other. The new code is shown once. Needs a reason.
     */
    @Transactional
    public Issued reissue(TenantId tenantId, UUID oldCardId, String reason, UUID userId, String userName) {
        requireOn(tenantId);
        PosCard old = lock(tenantId, oldCardId);
        Instant now = Instant.now();
        String why = PosCardRules.reissueProblem(old.getStatus(), old.getExpiresAt(), now, old.getBalance(), reason);
        if (why != null) throw new HandyFlowException(why, HttpStatus.BAD_REQUEST, "CARD_REISSUE");
        BigDecimal moved = old.getBalance();
        String r = reason.trim();
        PosCardRules.Entry cancel = PosCardRules.cancel(moved, oldCardId);
        entries.save(PosCardEntry.create(tenantId, oldCardId, cancel.type(), cancel.amount(), oldCardId, "Replaced: " + r, userId, userName, null, cancel.key()));
        if (cards.cancel(tenantId, oldCardId, userId, now, "Replaced: " + r) != 1) throw new HandyFlowException("The card could not be replaced", HttpStatus.CONFLICT, "CARD_STATE");
        Issued fresh = mint(tenantId, old.getKind(), moved, old.getCustomerId(), null, null, old.getExpiresAt(), userId, userName, now);
        CardView live = activate(tenantId, fresh.card().id(), userId, userName);
        trail.record(tenantId, "POS_CARD_REISSUED", "POS_CARD", oldCardId, audit("lastFour", old.getLastFour(), "balance", moved),
                audit("newLastFour", PosCardRules.lastFourOfMask(live.maskedCode()), "newCardId", live.id(), "reason", r));
        return new Issued(live, fresh.code());
    }

    /** The liability report: what is owed on cards, what has moved, and a proof that the two agree. Read-only. */
    @Transactional(readOnly = true)
    public Liability liability(TenantId tenantId) {
        requireOn(tenantId);
        Instant now = Instant.now();
        Map<String, BigDecimal> byType = new LinkedHashMap<>();
        for (Object[] row : entries.sumByType(tenantId)) byType.put((String) row[0], (BigDecimal) row[1]);
        List<LiabilityRow> rows = new ArrayList<>();
        BigDecimal all = BigDecimal.ZERO;
        for (Object[] r : cards.balanceByKindStatus(tenantId)) {
            BigDecimal bal = (BigDecimal) r[3];
            rows.add(new LiabilityRow((String) r[0], (String) r[1], ((Number) r[2]).longValue(), bal));
            all = all.add(bal);
        }
        BigDecimal diff = PosCardRules.reconcileDifference(byType, all);
        List<UUID> drift = entries.cardsOutOfBalance(tenantId);
        BigDecimal soon = cards.expiringBalance(tenantId, now, now.plus(Duration.ofDays(30)));
        BigDecimal due = cards.dueBalance(tenantId, now);
        return new Liability(now, rows, all, nz(byType.get(PosCardRules.ISSUE)), nz(byType.get(PosCardRules.REDEEM)).negate(),
                nz(byType.get(PosCardRules.RETURN_TO_CARD)), nz(byType.get(PosCardRules.ADJUST)),
                nz(byType.get(PosCardRules.EXPIRE)).negate(), nz(byType.get(PosCardRules.CANCEL)).negate(), soon, due, diff, drift.size());
    }

    private static BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }

    /** PENDING to ACTIVE, once. A retry on an already active card is refused and changes nothing. */
    @Transactional
    public CardView activate(TenantId tenantId, UUID cardId, UUID userId, String userName) {
        requireOn(tenantId);
        PosCard c = lock(tenantId, cardId);
        if (!PosCardRules.PENDING.equals(c.getStatus())) throw new HandyFlowException("Only a card that has not been activated can be activated", HttpStatus.CONFLICT, "CARD_STATE");
        Instant now = Instant.now();
        PosCardRules.Entry e = new PosCardRules.Entry(PosCardRules.ACTIVATE, BigDecimal.ZERO, PosCardRules.key(PosCardRules.ACTIVATE, cardId, cardId));
        entries.save(PosCardEntry.create(tenantId, cardId, e.type(), e.amount(), cardId, null, userId, userName, null, e.key()));
        if (cards.activate(tenantId, cardId, now) != 1) throw new HandyFlowException("The card could not be activated", HttpStatus.CONFLICT, "CARD_STATE");
        trail.record(tenantId, "POS_CARD_ACTIVATED", "POS_CARD", cardId, null, audit("lastFour", c.getLastFour()));
        return view(cards.findOne(tenantId, cardId).orElseThrow(), now);
    }

    /** Cancels a card, taking off exactly what remains. Needs a reason. The amount is reported as cancelled, not dropped. */
    @Transactional
    public CardView cancel(TenantId tenantId, UUID cardId, String reason, UUID userId, String userName) {
        requireOn(tenantId);
        PosCard c = lock(tenantId, cardId);
        String why = PosCardRules.cancelProblem(c.getStatus(), reason);
        if (why != null) throw new HandyFlowException(why, HttpStatus.BAD_REQUEST, "CARD_CANCEL");
        BigDecimal remaining = c.getBalance();
        PosCardRules.Entry e = PosCardRules.cancel(remaining, cardId);
        entries.save(PosCardEntry.create(tenantId, cardId, e.type(), e.amount(), cardId, reason.trim(), userId, userName, null, e.key()));
        Instant now = Instant.now();
        if (cards.cancel(tenantId, cardId, userId, now, reason.trim()) != 1) throw new HandyFlowException("The card could not be cancelled", HttpStatus.CONFLICT, "CARD_STATE");
        trail.record(tenantId, "POS_CARD_CANCELLED", "POS_CARD", cardId, audit("status", c.getStatus(), "balance", remaining),
                audit("status", PosCardRules.CANCELLED, "cancelledAmount", remaining, "reason", reason.trim()));
        return view(cards.findOne(tenantId, cardId).orElseThrow(), now);
    }

    // ── Look up ───────────────────────────────────────────────────────────────

    /**
     * Finds a card by its code. A wrong or badly formed code counts as a miss against the person asking; after the owner's number of misses lookups are refused
     * for the owner's period. Every miss, and a lookup refused by the lock, gets the same plain message, and the code is never repeated back.
     */
    @Transactional(readOnly = true)
    public CardView lookup(TenantId tenantId, UUID userId, String code) {
        return view(resolveForSpend(tenantId, userId, code), Instant.now());
    }

    /** The same lookup and the same lock, returning the card itself for a sale to spend from. */
    @Transactional(readOnly = true)
    public PosCard resolveForSpend(TenantId tenantId, UUID userId, String code) {
        Settings st = requireOn(tenantId);
        String who = tenantId.getValue() + ":" + userId;
        Instant now = Instant.now();
        PosCardRules.LookupState state = misses.getOrDefault(who, PosCardRules.afterHit());
        if (!PosCardRules.lookupAllowed(state.lockedUntil(), now)) throw new HandyFlowException(NO_MATCH, HttpStatus.TOO_MANY_REQUESTS, "CARD_LOOKUP_LOCKED");
        PosCard card = PosCardRules.wellFormed(code) ? cards.findByHash(tenantId, PosCardRules.hash(code, secret)).orElse(null) : null;
        if (card == null) {
            misses.put(who, PosCardRules.afterMiss(state, st.lockFailures(), Duration.ofMinutes(st.lockMinutes()), now));
            throw new HandyFlowException(NO_MATCH, HttpStatus.NOT_FOUND, "CARD_NOT_FOUND");
        }
        misses.remove(who);
        return card;
    }

    /**
     * Takes {@code amount} from a card for a sale, under the card's row lock, once per sale and card (a repeat is ignored). Refused if the card is not
     * spendable or holds less. The caller's transaction decides whether the sale stands; a refusal here rolls the whole sale back.
     */
    @Transactional
    public void redeem(TenantId tenantId, UUID cardId, BigDecimal amount, UUID saleId, UUID userId, String userName) {
        requireOn(tenantId);
        PosCard c = lock(tenantId, cardId);
        PosCardRules.Entry e = PosCardRules.redeem(amount, saleId, cardId);
        if (entries.findByKey(tenantId, e.key()).isPresent()) return;
        String why = PosCardRules.redeemProblem(c.getStatus(), c.getExpiresAt(), Instant.now(), c.getBalance(), amount);
        if (why != null) throw new HandyFlowException(why, HttpStatus.CONFLICT, "CARD_REDEEM");
        entries.save(PosCardEntry.create(tenantId, cardId, e.type(), e.amount(), saleId, null, userId, userName, null, e.key()));
        if (cards.moveBalance(tenantId, cardId, c.getBalance(), c.getBalance().subtract(amount)) != 1) {
            throw new HandyFlowException("The card balance changed while this sale was being made. Try again.", HttpStatus.CONFLICT, "CARD_BALANCE");
        }
        trail.record(tenantId, "POS_CARD_REDEEMED", "POS_CARD", cardId, null, audit("lastFour", c.getLastFour(), "amount", amount, "saleId", saleId));
    }

    /** What each card that paid for the sale can still take back, in the order they were used. */
    @Transactional(readOnly = true)
    List<PosCardRules.Share> returnShares(TenantId tenantId, UUID saleId) {
        List<PosCardRules.Share> out = new ArrayList<>();
        for (UUID cardId : entries.cardsRedeemedBy(tenantId, saleId)) {
            BigDecimal redeemed = entries.redeemedBySale(tenantId, cardId, saleId);
            BigDecimal back = entries.returnedForSale(tenantId, cardId, saleId);
            out.add(new PosCardRules.Share(cardId, redeemed.subtract(back)));
        }
        return out;
    }

    /**
     * Puts {@code amount} back on a card for a refund or a void of a sale it paid for. The entry refers to the original sale; {@code token} (the refund
     * or void id) makes a repeat do nothing. Never more than the sale took from the card, and never onto a cancelled or expired card.
     */
    @Transactional
    public void returnToCard(TenantId tenantId, UUID cardId, BigDecimal amount, UUID saleId, UUID token, String reason, UUID userId, String userName) {
        requireOn(tenantId);
        PosCard c = lock(tenantId, cardId);
        PosCardRules.Entry e = PosCardRules.returnToCard(amount, token, cardId);
        if (entries.findByKey(tenantId, e.key()).isPresent()) return;
        String why = PosCardRules.returnableProblem(c.getStatus(), c.getExpiresAt(), Instant.now());
        if (why == null) why = PosCardRules.returnProblem(c.getStatus(), entries.redeemedBySale(tenantId, cardId, saleId), entries.returnedForSale(tenantId, cardId, saleId), amount);
        if (why != null) throw new HandyFlowException(why, HttpStatus.CONFLICT, "CARD_RETURN");
        entries.save(PosCardEntry.create(tenantId, cardId, e.type(), e.amount(), saleId, reason, userId, userName, null, e.key()));
        if (cards.moveBalance(tenantId, cardId, c.getBalance(), c.getBalance().add(amount)) != 1) {
            throw new HandyFlowException("The card balance changed while this was being made. Try again.", HttpStatus.CONFLICT, "CARD_BALANCE");
        }
        trail.record(tenantId, "POS_CARD_RETURNED", "POS_CARD", cardId, null, audit("lastFour", c.getLastFour(), "amount", amount, "saleId", saleId, "reason", reason));
    }

    /** True when the sale was paid, wholly or in part, by gift card. */
    @Transactional(readOnly = true)
    public boolean paidByCard(TenantId tenantId, UUID saleId) {
        return entries.countRedemptionsForSale(tenantId, saleId) > 0;
    }

    @Transactional(readOnly = true)
    public CardDetail get(TenantId tenantId, UUID cardId) {
        requireOn(tenantId);
        PosCard c = cards.findOne(tenantId, cardId).orElseThrow(() -> new HandyFlowException("Card not found", HttpStatus.NOT_FOUND, "CARD_NOT_FOUND"));
        List<EntryView> list = new ArrayList<>();
        for (PosCardEntry e : entries.findByCard(tenantId, cardId)) list.add(new EntryView(e.getEntryType(), e.getAmount(), e.getReason(), e.getCreatedByName(), e.getCreatedAt()));
        return new CardDetail(view(c, Instant.now()), list);
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    Settings requireOn(TenantId tenantId) {
        Settings st = settings(tenantId);
        if (!st.enabled()) throw new HandyFlowException(NOT_ON, HttpStatus.CONFLICT, "CARDS_OFF");
        if (secret == null) throw new HandyFlowException("Gift cards are not set up on the server", HttpStatus.CONFLICT, "CARD_SECRET_MISSING");
        return st;
    }

    PosCard lock(TenantId tenantId, UUID cardId) {
        return cards.lockOne(tenantId, cardId).orElseThrow(() -> new HandyFlowException("Card not found", HttpStatus.NOT_FOUND, "CARD_NOT_FOUND"));
    }

    private static Instant startOfDay(Instant now) { return ZonedDateTime.ofInstant(now, ZONE_SA).toLocalDate().atStartOfDay(ZONE_SA).toInstant(); }

    static CardView view(PosCard c, Instant now) {
        String problem = PosCardRules.spendableProblem(c.getStatus(), c.getExpiresAt(), now);
        return new CardView(c.getId(), c.getKind(), PosCardRules.mask(c.getLastFour()), c.getStatus(), c.getFaceValue(), c.getBalance(),
                c.getExpiresAt(), c.getCustomerId(), c.getIssuedAt(), c.getActivatedAt(), problem == null, problem);
    }

    private static Map<String, Object> audit(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) if (kv[i + 1] != null) m.put((String) kv[i], kv[i + 1] instanceof UUID ? kv[i + 1].toString() : kv[i + 1]);
        return m;
    }
}
