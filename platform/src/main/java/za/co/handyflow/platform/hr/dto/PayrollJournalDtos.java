package za.co.handyflow.platform.hr.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class PayrollJournalDtos {

    private PayrollJournalDtos() {}

    /** Account codes in the company's own chart of accounts. A blank code means not chosen. */
    public record Codes(String salaries, String employerCost, String paye, String uif, String sdl, String netPay, String deductions, String eti) {}

    public record Settings(boolean enabled, Codes codes, Instant setAt, String note) {}

    public record SetSettings(Boolean enabled, Codes codes, String reason) {}

    public record Line(String label, String accountCode, BigDecimal debit, BigDecimal credit) {}

    /** What posting a pay run would do, or did. {@code problem} says why it cannot be posted now. */
    public record Preview(UUID payRunId, String payRunNumber, String payRunStatus, boolean enabled, boolean posted, String entryNumber,
                          Instant postedAt, List<Line> lines, BigDecimal total, String problem) {}

    /** A cost centre's own expense accounts; a blank code means the company's account is used. */
    public record CentreAccounts(UUID costCentreId, String code, String name, String salaries, String employerCost, Instant setAt) {}

    public record CentreView(List<CentreAccounts> centres, String note) {}

    public record SetCentreAccounts(String salaries, String employerCost, String reason) {}
}
