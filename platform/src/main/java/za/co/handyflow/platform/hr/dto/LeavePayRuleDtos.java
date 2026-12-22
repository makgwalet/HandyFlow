package za.co.handyflow.platform.hr.dto;

import java.math.BigDecimal;
import java.time.Instant;

public final class LeavePayRuleDtos {

    private LeavePayRuleDtos() {}

    /** One leave type and what it pays today. {@code chosen} is false while the company has not set a rule (full pay, as before). */
    public record Row(String leaveType, String mode, BigDecimal percent, String summary, boolean chosen, Instant setAt) {}

    public record SetRequest(String mode, BigDecimal percent, String reason) {}
}
