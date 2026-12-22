package za.co.handyflow.platform.hr.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public final class UifDeclarationDtos {
    private UifDeclarationDtos() {}

    /** {@code uifReference} as the Department writes it, for example 1234567/8. Empty values when nothing has been entered. */
    public record Settings(boolean set, String uifReference, String payeNumber, String contactPerson, String contactPhone, String contactEmail, LocalDateTime setAt) {}

    public record SetSettings(String uifReference, String payeNumber, String contactPerson, String contactPhone, String contactEmail, String reason) {}

    public record Check(String filename, int employees, BigDecimal totalRemuneration, BigDecimal totalSubjectToUif, BigDecimal totalUif, boolean agreesWithEmp201,
                        List<String> problems) {}
}
