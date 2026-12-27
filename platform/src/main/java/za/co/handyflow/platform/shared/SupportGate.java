package za.co.handyflow.platform.shared;

import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

/**
 * Decides on every request that HandyFlow staff make in a customer's company, from the session in the database. A session that was ended is closed at the next click.
 * Without this bean no such request is let through.
 */
public interface SupportGate {

    /** What stays hidden unless the customer allows it, or two people agreed on it in an emergency. */
    enum Hidden { HEALTH, PAYROLL, IDENTITY }

    /** @param code null when the request may go on */
    record Answer(String code, String message, Set<Hidden> hidden) {
        public static Answer closed(String code, String message) { return new Answer(code, message, EnumSet.allOf(Hidden.class)); }
        public boolean open() { return code == null; }
    }

    Answer ask(UUID session, UUID tenant, String method, String path);
}
