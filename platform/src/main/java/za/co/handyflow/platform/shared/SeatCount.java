package za.co.handyflow.platform.shared;

import java.util.Map;
import java.util.UUID;

/**
 * How many people of a company count as platform seats. The one place that decides it, for the invoice, the Usage screen, the preview of a change and the limit on
 * invitations. Field workers are not seats. Somebody whose seat in a module is paid for is not counted again here.
 */
public interface SeatCount {

    /** @param active everybody who may sign in on the web, field workers left out @param covered those paid for by a module, each once @param byModule how many of them by module; somebody in two modules is in both */
    record Seats(int active, int covered, Map<String, Integer> byModule) {
        public int billable() { return active - covered; }
    }

    Seats now(UUID tenantId);
}
