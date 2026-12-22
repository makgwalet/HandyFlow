package za.co.handyflow.platform.hr.dto;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public final class PayslipDeliveryDtos {
    private PayslipDeliveryDtos() {}

    public record Settings(boolean emailEnabled, LocalDateTime setAt) {}

    public record SetSettings(boolean emailEnabled, String reason) {}

    /** What happened to each payslip last: {@code status} is NOT_SENT when nothing was tried. The address is masked. */
    public record Line(UUID payslipId, String employeeName, String maskedEmail, String status, String detail, LocalDateTime at) {}

    public record Status(UUID payRunId, String payRunNumber, boolean emailEnabled, int sent, int failed, int notSent, List<Line> lines) {}

    public record SendResult(int sent, int failed, int skipped, int remaining, List<String> notes) {}
}
