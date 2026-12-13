package za.co.handyflow.platform.contracting.domain.model;

import java.time.LocalDate;
import java.time.ZoneId;

/** "Today" for contracts is the South African day, whatever zone the server runs in (a contract that ends today ends at midnight in Johannesburg). */
public final class ContractClock {
    private ContractClock() {}

    public static final ZoneId ZONE = ZoneId.of("Africa/Johannesburg");

    public static LocalDate today() { return LocalDate.now(ZONE); }
}
