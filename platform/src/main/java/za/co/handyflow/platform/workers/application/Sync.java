package za.co.handyflow.platform.workers.application;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import za.co.handyflow.platform.identity.WorkerMemberships;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.SyncHandler;
import za.co.handyflow.platform.shared.WorkerToken;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Work that phones saved while there was no signal (decisions of 23 December 2026). Each item stands on its own: one that is refused does not hold up the others.
 * <ul>
 *   <li>SYNCED: it is in the application. REJECTED: it can never be. CONFLICT: the records have moved on, and a supervisor decides; nothing was overwritten.
 *       PENDING_SYNC: not now, the phone keeps it and tries again.</li>
 *   <li>The ID comes from the phone. An item that was here before gets its first answer again and is not done twice.</li>
 *   <li>Who did it, on which phone, when by the clock of the phone and when it arrived are all kept.</li>
 *   <li>Payments, approvals, permission changes and ledger postings are not accepted at all: {@link WorkerRules#neverOffline}, checked when the server starts.</li>
 * </ul>
 */
@Slf4j
@Service
public class Sync {

    public enum State { PENDING_SYNC, SYNCED, REJECTED, CONFLICT }

    /** @param offset of the clock of the phone, such as +02:00 */
    public record Item(UUID id, String type, JsonNode payload, Instant capturedAt, String offset) {}

    /** @param repeated it was here before; this is the first answer @param forReview accepted, but somebody will look at it */
    public record Result(UUID id, State state, String code, String message, boolean repeated, boolean forReview) {}

    public record Waiting(UUID id, String app, String type, String person, String phone, Instant capturedAt, Instant receivedAt, State state, String code, String message, String review, JsonNode payload) {}

    private record Kept(UUID member, String hash, State state, String code, String message, boolean review) {}
    private record Outcome(State state, String code, String message) {}

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final WorkerMemberships members;
    private final WorkerSignIn signIn;
    private final ActivityDays days;
    private final Clock clock;
    private final Map<String, SyncHandler> handlers = new TreeMap<>();
    /** The same content gives the same text, whatever order the phone wrote it in. */
    private static final ObjectMapper JSON = new ObjectMapper().configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true);

    public Sync(JdbcTemplate jdbc, TransactionTemplate tx, WorkerMemberships members, WorkerSignIn signIn, ActivityDays days, Clock clock, List<SyncHandler> all) {
        this.jdbc = jdbc; this.tx = tx; this.members = members; this.signIn = signIn; this.days = days; this.clock = clock;
        for (SyncHandler h : all) {
            Set<String> types = new HashSet<>(h.types()); types.addAll(h.fileTypes());
            for (String t : types) if (WorkerRules.neverOffline(t)) throw new IllegalStateException(t + " of the app " + h.app() + " is never done offline. Give it an ordinary endpoint.");
            if (handlers.put(h.app(), h) != null) throw new IllegalStateException("Two handlers for the app " + h.app());
        }
    }

    // ── From the phone ──────────────────────────────────────────────────────────────────────────────────────────────

    public List<Result> batch(TenantId tenant, UUID person, WorkerToken from, List<Item> items) {
        if (items.size() > WorkerRules.MOST_ITEMS) throw WorkerSignIn.refuse(HttpStatus.UNPROCESSABLE_ENTITY, "TOO_MANY", "Send at most " + WorkerRules.MOST_ITEMS + " items at a time.");
        Instant ended = mayStillSend(person, from);
        List<Result> out = new ArrayList<>();
        for (Item i : items) out.add(one(tenant, person, from, i, null, ended));
        return out;
    }

    /** A photo or another file, one at a time. Nothing about it is kept when it cannot be taken now: the phone still has it. */
    public Result file(TenantId tenant, UUID person, WorkerToken from, Item item, SyncHandler.File file) { return one(tenant, person, from, item, file, mayStillSend(person, from)); }

    /** @return the end of the membership when it is over; then only work from before it is taken, and somebody looks at it */
    private Instant mayStillSend(UUID person, WorkerToken from) {
        WorkerMemberships.State m = members.of(person);
        Instant now = clock.instant();
        if (m.open()) {
            if (!signIn.hasApp(person, from.app()) || signIn.rights(m, from.app()).isEmpty()) throw WorkerSignIn.refuse(HttpStatus.FORBIDDEN, "APP_NOT_ALLOWED", "You do not have this app any more. Ask your supervisor.");
            return null;
        }
        if (m.endedAt() == null || m.endedAt().isAfter(now)) throw WorkerSignIn.refuse(HttpStatus.FORBIDDEN, "ACCESS_PAUSED", "Your access is paused. What you saved stays on this phone.");
        if (m.endedAt().plus(WorkerRules.AFTER_END).isBefore(now)) throw WorkerSignIn.refuse(HttpStatus.FORBIDDEN, "ACCESS_ENDED", "Your access has ended.");
        return m.endedAt();
    }

    private Result one(TenantId tenant, UUID person, WorkerToken from, Item item, SyncHandler.File file, Instant ended) {
        if (item == null || item.id() == null) return new Result(null, State.REJECTED, "ID_MISSING", "The item has no ID.", false, false);
        String text = item.type() + "\n" + text(item.payload());
        String hash = WorkerRules.sha256(file == null ? text : text + "\n" + file.bytes().length + "\n" + java.util.Arrays.hashCode(file.bytes()));
        Kept before = kept(tenant, from.app(), item.id());
        if (before != null) return again(item.id(), before, person, hash);
        String review = ended == null ? null : "AFTER_END";
        Outcome no = refusal(from.app(), item, file, ended);
        if (no == null && ended == null && old(tenant, item)) {
            if (file != null) review = "OLD";   // a photo changes no stock, and losing it helps nobody
            else no = new Outcome(State.CONFLICT, "OFFLINE_TOO_LONG", "It was done more than " + signIn.offlineHours(tenant.getValue()) + " hours ago. A supervisor has to look at it.");
        }
        if (no != null) return keep(tenant, person, from, item, hash, no, review, file != null);

        String why = review;
        try {
            Result r = tx.execute(s -> {
                // Two answers to one item: the second waits here for the first, then finds it.
                if (insert(tenant, person, from, item, hash, new Outcome(State.SYNCED, null, null), why, null) == 0) return again(item.id(), kept(tenant, from.app(), item.id()), person, hash);
                handlers.get(from.app()).apply(new SyncHandler.Item(tenant, person, item.id(), item.type(), item.payload(), item.capturedAt(), file));
                days.count(tenant.getValue(), person, from.app(), item.capturedAt());
                return new Result(item.id(), State.SYNCED, null, null, false, why != null);
            });
            return r;
        } catch (RuntimeException e) {
            Outcome o = outcome(e);
            if (o.state() == State.PENDING_SYNC) { log.error("SYNC of {} {} failed on our side", from.app(), item.id(), e); return new Result(item.id(), o.state(), o.code(), o.message(), false, false); }
            return keep(tenant, person, from, item, hash, o, review, file != null);
        }
    }

    /** What can be said without looking at the records. */
    private Outcome refusal(String app, Item i, SyncHandler.File file, Instant ended) {
        SyncHandler h = handlers.get(app);
        if (i.type() != null && WorkerRules.neverOffline(i.type())) return new Outcome(State.REJECTED, "NEVER_OFFLINE", "This can only be done with signal.");
        if (h == null || i.type() == null || !(file == null ? h.types() : h.fileTypes()).contains(i.type())) return new Outcome(State.REJECTED, "TYPE_UNKNOWN", "This version of the server does not know this kind of work.");
        if (i.capturedAt() == null) return new Outcome(State.REJECTED, "TIME_MISSING", "It does not say when it was done.");
        if (ended != null && i.capturedAt().isAfter(ended)) return new Outcome(State.REJECTED, "AFTER_END", "This was done after your last day.");
        if (i.capturedAt().isAfter(clock.instant().plus(WorkerRules.FUTURE_SKEW))) return new Outcome(State.CONFLICT, "CLOCK_WRONG", "The clock of the phone was ahead. A supervisor has to look at it.");
        return null;
    }

    private boolean old(TenantId tenant, Item i) { return i.capturedAt().isBefore(clock.instant().minus(Duration.ofHours(signIn.offlineHours(tenant.getValue())))); }

    private Result again(UUID id, Kept k, UUID person, String hash) {
        // The same ID for something else is a fault of the phone. It does not learn what the other thing was.
        if (!k.member().equals(person) || !k.hash().equals(hash)) return new Result(id, State.REJECTED, "ID_USED", "This ID was used for something else.", false, false);
        return new Result(id, k.state(), k.code(), k.message(), true, k.review());
    }

    private Result keep(TenantId tenant, UUID person, WorkerToken from, Item item, String hash, Outcome o, String review, boolean file) {
        if (file) return new Result(item.id(), o.state() == State.CONFLICT ? State.PENDING_SYNC : o.state(), o.code(), o.message(), false, false);
        // Only what a supervisor decides about keeps its content. Without a time it would not fit into the table.
        Item stored = item.capturedAt() != null ? item : new Item(item.id(), item.type(), item.payload(), clock.instant(), item.offset());
        int n = tx.execute(s -> insert(tenant, person, from, stored, hash, o, o.state() == State.CONFLICT ? null : review, o.state() == State.CONFLICT ? text(item.payload()) : null));
        return n == 0 ? again(item.id(), kept(tenant, from.app(), item.id()), person, hash) : new Result(item.id(), o.state(), o.code(), o.message(), false, false);
    }

    private int insert(TenantId tenant, UUID person, WorkerToken from, Item i, String hash, Outcome o, String review, String payload) {
        String type = i.type() == null ? "?" : i.type().length() > 40 ? i.type().substring(0, 40) : i.type();
        return jdbc.update("INSERT INTO sync_items (tenant_id, app, id, membership_id, device_id, type, payload, payload_hash, captured_at, captured_offset, received_at, state, code, message, review) VALUES (?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT DO NOTHING",
                tenant.getValue(), from.app(), i.id(), person, from.deviceId(), type, payload, hash, Timestamp.from(i.capturedAt()), i.offset() != null && i.offset().matches("[+-][0-9]{2}:[0-9]{2}|Z") ? i.offset() : null, Timestamp.from(clock.instant()), o.state().name(), o.code(), o.message(), review);
    }

    private Kept kept(TenantId tenant, String app, UUID id) {
        return jdbc.query("SELECT membership_id, payload_hash, state, code, message, review IS NOT NULL FROM sync_items WHERE tenant_id = ? AND app = ? AND id = ?",
                (rs, i) -> new Kept(rs.getObject(1, UUID.class), rs.getString(2), State.valueOf(rs.getString(3)), rs.getString(4), rs.getString(5), rs.getBoolean(6)), tenant.getValue(), app, id).stream().findFirst().orElse(null);
    }

    /** See {@link SyncHandler} for what each exception means. */
    static Outcome outcome(RuntimeException e) {
        if (e instanceof HandyFlowException h) return byStatus(h.getStatus().value(), h.getErrorCode(), h.getMessage());
        if (e instanceof ResponseStatusException r) return byStatus(r.getStatusCode().value(), null, r.getReason());
        if (e instanceof IllegalStateException) return new Outcome(State.CONFLICT, "MOVED_ON", cut(e.getMessage()));
        if (e instanceof IllegalArgumentException || e instanceof jakarta.validation.ConstraintViolationException) return new Outcome(State.REJECTED, "NOT_VALID", cut(e.getMessage()));
        return new Outcome(State.PENDING_SYNC, "TRY_AGAIN", "This could not be saved now. It stays on the phone and is sent again.");
    }

    private static Outcome byStatus(int status, String code, String message) {
        if (status == 409 || status == 422) return new Outcome(State.CONFLICT, code == null ? "MOVED_ON" : code, cut(message));
        if (status >= 500 || status == 402 || status == 429) return new Outcome(State.PENDING_SYNC, code == null ? "TRY_AGAIN" : code, cut(message));
        return new Outcome(State.REJECTED, code == null ? "NOT_VALID" : code, cut(message));
    }

    // ── For the supervisor ──────────────────────────────────────────────────────────────────────────────────────────

    public List<Waiting> waiting(TenantId tenant) {
        return jdbc.query("""
                SELECT s.id, s.app, s.type, trim(u.first_name || ' ' || u.last_name), d.name, s.captured_at, s.received_at, s.state, s.code, s.message, s.review, s.payload::text
                  FROM sync_items s JOIN users u ON u.id = s.membership_id LEFT JOIN worker_devices d ON d.id = s.device_id
                 WHERE s.tenant_id = ? AND s.reviewed_at IS NULL AND (s.state = 'CONFLICT' OR s.review IS NOT NULL) ORDER BY s.received_at LIMIT 200""",
                (rs, i) -> new Waiting(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getTimestamp(6).toInstant(), rs.getTimestamp(7).toInstant(), State.valueOf(rs.getString(8)), rs.getString(9), rs.getString(10), rs.getString(11), parse(rs.getString(12))), tenant.getValue());
    }

    /**
     * @param again true: put it into the application now, in the name of the person who did it. False: close it, seen and settled in another way
     * @return the state afterwards; still CONFLICT when the application refuses it again
     */
    public Result settle(TenantId tenant, UUID by, String app, UUID id, boolean again, String note) {
        String why = Workers.reason(note);
        record Row(UUID member, UUID device, String type, String payload, Instant captured, State state) {}
        try {
            return tx.execute(s -> {
                Row r = jdbc.query("SELECT membership_id, device_id, type, payload::text, captured_at, state FROM sync_items WHERE tenant_id = ? AND app = ? AND id = ? AND reviewed_at IS NULL AND (state = 'CONFLICT' OR review IS NOT NULL) FOR UPDATE",
                        (rs, i) -> new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getTimestamp(5).toInstant(), State.valueOf(rs.getString(6))), tenant.getValue(), app, id).stream().findFirst()
                        .orElseThrow(() -> WorkerSignIn.refuse(HttpStatus.NOT_FOUND, "NOT_FOUND", "It is settled already, or not known."));
                if (r.member().equals(by)) throw WorkerSignIn.refuse(HttpStatus.FORBIDDEN, "NOT_YOURSELF", "Somebody else has to settle your own work.");
                boolean apply = again && r.state() == State.CONFLICT;
                if (apply) {
                    handlers.get(app).apply(new SyncHandler.Item(tenant, r.member(), id, r.type(), parse(r.payload()), r.captured(), null));
                    days.count(tenant.getValue(), r.member(), app, r.captured());
                }
                State now = apply ? State.SYNCED : r.state() == State.CONFLICT ? State.REJECTED : r.state();
                jdbc.update("UPDATE sync_items SET state = ?, code = CASE WHEN ? = 'REJECTED' THEN 'CLOSED_BY_SUPERVISOR' END, message = CASE WHEN ? = 'REJECTED' THEN ? END, payload = NULL, reviewed_by = ?, reviewed_at = ?, review_note = ? WHERE tenant_id = ? AND app = ? AND id = ?",
                        now.name(), now.name(), now.name(), why, by, Timestamp.from(clock.instant()), why, tenant.getValue(), app, id);
                members.record(tenant, by, null, apply ? "WORKER_SYNC_ACCEPTED" : "WORKER_SYNC_CLOSED", "SYNC_ITEM", id, r.type(), Map.of("app", app, "note", why));
                return new Result(id, now, null, null, false, false);
            });
        } catch (RuntimeException e) {
            if (e instanceof HandyFlowException h && (h.getErrorCode().equals("NOT_YOURSELF") || h.getErrorCode().equals("NOT_FOUND"))) throw e;
            Outcome o = outcome(e);
            if (o.state() == State.PENDING_SYNC) throw e;
            return new Result(id, State.CONFLICT, o.code(), o.message(), false, false);
        }
    }

    private static String text(JsonNode n) {
        // Through plain maps, because a tree keeps the order it was written in.
        try { return n == null ? "null" : JSON.writeValueAsString(JSON.treeToValue(n, Object.class)); } catch (JsonProcessingException e) { throw new IllegalArgumentException("The content could not be read."); }
    }

    private static JsonNode parse(String s) { try { return s == null ? null : JSON.readTree(s); } catch (JsonProcessingException e) { return null; } }

    private static String cut(String s) { return s == null || s.isBlank() ? "It was refused." : s.length() > 500 ? s.substring(0, 500) : s; }
}
