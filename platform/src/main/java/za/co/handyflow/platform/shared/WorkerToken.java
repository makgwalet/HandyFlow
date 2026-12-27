package za.co.handyflow.platform.shared;

import java.util.UUID;

/**
 * What the token of an app says besides who it is. On the request as {@link #ATTRIBUTE}.
 *
 * @param sendOnly may only send what was saved on the phone: somebody else has the shared phone now, or the person has left
 */
public record WorkerToken(String app, UUID deviceId, UUID sessionId, boolean sendOnly) {
    public static final String ATTRIBUTE = "handyflow.worker-token";
}
