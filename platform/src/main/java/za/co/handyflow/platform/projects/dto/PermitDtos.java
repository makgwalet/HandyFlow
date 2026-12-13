package za.co.handyflow.platform.projects.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import za.co.handyflow.platform.projects.application.internal.PermitRules;
import za.co.handyflow.platform.projects.domain.model.SiteInduction;
import za.co.handyflow.platform.projects.domain.model.WorkPermit;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Request and response shapes for permits to work and site inductions. */
public final class PermitDtos {
    private PermitDtos() {}

    public record PermitRequest(@NotBlank String permitType, @NotBlank @Size(max = 2000) String description, @Size(max = 200) String location,
                                @NotBlank @Size(max = 200) String holderName, @Size(max = 200) String holderCompany, @Size(max = 8000) String precautions,
                                @NotNull LocalDate validFrom, @NotNull LocalDate validUntil) {}

    public record FinishRequest(@Size(max = 1000) String note) {}

    public record InductionRequest(@NotBlank @Size(max = 200) String personName, @Size(max = 200) String company, @NotNull LocalDate inductedOn,
                                   LocalDate validUntil, @Size(max = 1000) String topics) {}

    /** {@code state} is what the permit is today: ACTIVE, PENDING, EXPIRED (issued but past its end date), CLOSED or CANCELLED. */
    public record PermitView(UUID id, int permitNumber, String label, String permitType, String description, String location, String holderName,
                             String holderCompany, String precautions, LocalDate validFrom, LocalDate validUntil, String status, String state,
                             String issuedByName, LocalDate closedOn, String closedByName, String closeNote) {
        public static PermitView of(WorkPermit p, LocalDate today) {
            return new PermitView(p.getId(), p.getPermitNumber(), String.format("PTW-%03d", p.getPermitNumber()), p.getPermitType(), p.getDescription(), p.getLocation(),
                    p.getHolderName(), p.getHolderCompany(), p.getPrecautions(), p.getValidFrom(), p.getValidUntil(), p.getStatus(),
                    PermitRules.effectiveStatus(p.getStatus(), p.getValidFrom(), p.getValidUntil(), today), p.getIssuedByName(), p.getClosedOn(),
                    p.getClosedByName(), p.getCloseNote());
        }
    }

    /** {@code state}: NONE (no expiry), VALID, EXPIRING (30 days) or EXPIRED. */
    public record InductionView(UUID id, String personName, String company, LocalDate inductedOn, LocalDate validUntil, String topics, String inductedBy, String state) {
        public static InductionView of(SiteInduction s, LocalDate today) {
            return new InductionView(s.getId(), s.getPersonName(), s.getCompany(), s.getInductedOn(), s.getValidUntil(), s.getTopics(), s.getInductedBy(),
                    PermitRules.inductionState(s.getValidUntil(), today));
        }
    }

    public record Summary(int activePermits, int expiredPermits, int inductedPeople, int inductionsExpiring, int inductionsExpired) {}

    public record Overview(Summary summary, List<PermitView> permits, List<InductionView> inductions) {}
}
