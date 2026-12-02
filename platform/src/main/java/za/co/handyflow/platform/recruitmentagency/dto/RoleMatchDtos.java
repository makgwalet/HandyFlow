package za.co.handyflow.platform.recruitmentagency.dto;

import java.util.List;
import java.util.UUID;

public final class RoleMatchDtos {
    private RoleMatchDtos() {}

    public record RoleMatch(UUID candidateId, String fullName, String currentTitle, String city, Integer yearsExperience,
                            String noticePeriod, String skills, boolean hasCv, int score, List<String> matchedMust,
                            List<String> missingMust, List<String> reasons, List<String> warnings) {}

    /** {@code hasCriteria} false means the role says too little to match on; the screen asks for more detail instead of a list. */
    public record RoleMatches(UUID requisitionId, String title, boolean hasCriteria, int considered, int alreadyOnRole,
                              List<RoleMatch> matches) {}
}
