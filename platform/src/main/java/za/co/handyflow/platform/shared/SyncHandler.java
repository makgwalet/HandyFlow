package za.co.handyflow.platform.shared;

import com.fasterxml.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/**
 * Puts work that a phone saved into a module. Called in a transaction of its own for each item, after the platform has checked the person, the phone, the time and
 * whether the item was here before.
 * <p>
 * Refuse with the usual exceptions. IllegalStateException, 409 and 422 mean that the records have moved on: a supervisor decides. IllegalArgumentException, 400, 403 and
 * 404 mean that it can never work. Anything else is a fault of ours, and the phone tries again later.
 */
public interface SyncHandler {

    /** @param id made on the phone; pass it on as clientRequestId where the module keeps one @param person the membership that did the work */
    record Item(TenantId tenant, UUID person, UUID id, String type, JsonNode payload, Instant capturedAt, File file) {}

    record File(String name, String contentType, byte[] bytes) {}

    /** The key of the app. */
    String app();

    /** Names such as LOAD_COMPLETE. A name that says it pays, approves, posts or gives rights is refused when the server starts: those are never done offline. */
    Set<String> types();

    /** Types that come with a file, through /sync/{app}/files. */
    default Set<String> fileTypes() { return Set.of(); }

    void apply(Item item);
}
