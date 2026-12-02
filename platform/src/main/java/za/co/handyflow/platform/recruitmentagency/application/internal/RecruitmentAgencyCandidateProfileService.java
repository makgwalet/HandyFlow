package za.co.handyflow.platform.recruitmentagency.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.recruitmentagency.domain.model.*;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyCandidateProfileRules.Completeness;
import za.co.handyflow.platform.recruitmentagency.domain.repository.*;
import za.co.handyflow.platform.recruitmentagency.dto.CandidateProfileDtos.*;
import za.co.handyflow.platform.recruitmentagency.dto.CandidateResponse;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import java.util.stream.Collectors;

/** The candidate page: who this person is at a glance, where they have been put forward, what they agreed to, and what has happened. */
@Service
@RequiredArgsConstructor
public class RecruitmentAgencyCandidateProfileService {

    private static final ZoneId ZONE = ZoneId.of("Africa/Johannesburg");
    private static final int ACTIVITY_LIMIT = 60;

    private final RecAgencyCandidateRepository candidateRepo;
    private final RecAgencyApplicationRepository applicationRepo;
    private final RecAgencyPlacementRepository placementRepo;
    private final RecAgencyPlacementStageHistoryRepository historyRepo;
    private final RecAgencyRequisitionRepository requisitionRepo;
    private final RecAgencyClientRepository clientRepo;
    private final RecAgencyCandidateConsentRepository consentRepo;

    @Transactional(readOnly = true)
    public CandidateProfileResponse profile(TenantId tenantId, UUID candidateId) {
        UUID tenant = tenantId.getValue();
        RecAgencyCandidate c = find(tenantId, candidateId);
        LocalDate today = LocalDate.now(ZONE);

        Map<UUID, RecAgencyRequisition> requisitions = requisitionRepo.findAllForTenant(tenant).stream()
                .collect(Collectors.toMap(RecAgencyRequisition::getId, r -> r));
        Map<UUID, String> clientNames = clientRepo.findAllForTenant(tenant).stream()
                .collect(Collectors.toMap(RecAgencyClient::getId, RecAgencyClient::getTradingName));
        java.util.function.Function<UUID, String> roleTitle = id -> requisitions.containsKey(id) ? requisitions.get(id).getTitle() : "a role";
        java.util.function.Function<UUID, String> clientName = id -> {
            RecAgencyRequisition r = requisitions.get(id);
            return r == null ? "a client" : clientNames.getOrDefault(r.getClientId(), "a client");
        };

        List<RecAgencyApplication> apps = applicationRepo.findForCandidate(tenant, candidateId);
        List<RecAgencyPlacement> placements = placementRepo.findByCandidate(candidateId);
        Map<UUID, List<RecAgencyPlacementStageHistory>> history = placements.isEmpty() ? Map.of()
                : historyRepo.findForPlacements(placements.stream().map(RecAgencyPlacement::getId).toList()).stream()
                        .collect(Collectors.groupingBy(RecAgencyPlacementStageHistory::getPlacementId));
        List<RecAgencyCandidateConsent> consents = consentRepo.findForCandidate(tenant, candidateId);

        List<ApplicationLine> applicationLines = apps.stream().map(a -> new ApplicationLine(a.getId(), a.getRequisitionId(),
                roleTitle.apply(a.getRequisitionId()), clientName.apply(a.getRequisitionId()), a.getStage(), a.getCreatedAt(),
                a.getRejectionReason())).toList();
        List<PlacementLine> placementLines = placements.stream().map(p -> new PlacementLine(p.getId(), p.getRequisitionId(),
                roleTitle.apply(p.getRequisitionId()), clientName.apply(p.getRequisitionId()), p.getStage(), p.getSubmittedAt(), p.getPlacedAt())).toList();
        List<ConsentLine> consentLines = consents.stream().map(k -> new ConsentLine(k.getPurpose(), k.getGrantedOn(), k.getExpiresOn(),
                k.getWithdrawnAt() != null ? "WITHDRAWN" : k.getExpiresOn().isBefore(today) ? "EXPIRED" : "ACTIVE")).toList();

        List<ActivityLine> activity = new ArrayList<>();
        activity.add(new ActivityLine(c.getCreatedAt(), "Added to the pool" + (c.getSource() == null ? "" : " (" + c.getSource().toLowerCase().replace('_', ' ') + ")")));
        for (RecAgencyApplication a : apps) {
            activity.add(new ActivityLine(a.getCreatedAt(), "Applied for " + roleTitle.apply(a.getRequisitionId()) + " at " + clientName.apply(a.getRequisitionId())));
            if ("REJECTED".equals(a.getStage())) {
                activity.add(new ActivityLine(a.getUpdatedAt(), "Not taken forward for " + roleTitle.apply(a.getRequisitionId())
                        + (a.getRejectionReason() == null || a.getRejectionReason().isBlank() ? "" : ": " + a.getRejectionReason())));
            }
        }
        for (RecAgencyPlacement p : placements) {
            for (RecAgencyPlacementStageHistory h : history.getOrDefault(p.getId(), List.of())) {
                activity.add(new ActivityLine(h.getChangedAt(), stageText(h.getToStage()) + " for " + roleTitle.apply(p.getRequisitionId())
                        + " at " + clientName.apply(p.getRequisitionId()) + (h.getNotes() == null || h.getNotes().isBlank() ? "" : " (" + h.getNotes() + ")")));
            }
        }
        for (RecAgencyCandidateConsent k : consents) {
            activity.add(new ActivityLine(k.getGrantedOn().atStartOfDay(ZONE).toInstant(), "Gave consent: " + k.getPurpose().toLowerCase().replace('_', ' ')));
            if (k.getWithdrawnAt() != null) activity.add(new ActivityLine(k.getWithdrawnAt(), "Withdrew consent: " + k.getPurpose().toLowerCase().replace('_', ' ')));
        }
        activity.sort(Comparator.comparing(ActivityLine::at, Comparator.nullsFirst(Comparator.naturalOrder())).reversed());

        boolean hasCv = c.getCvStorageKey() != null || c.getCvEvidenceId() != null;
        Completeness completeness = RecAgencyCandidateProfileRules.completeness(
                c.getEmail() != null || c.getPhone() != null, c.getCity() != null || c.getProvince() != null, c.getCurrentTitle() != null,
                c.getSkills() != null, c.getYearsExperience() != null, c.getHighestQualification() != null, c.getNoticePeriod() != null,
                c.getExpectedSalary() != null, c.getWorkAuthorisation() != null, hasCv);

        return new CandidateProfileResponse(toResponse(c, hasCv), c.getSummary(), c.getLinkedinUrl(), c.isWillingToRelocate(),
                c.getWorkPermitExpiresOn(), completeness,
                RecAgencyCandidateProfileRules.warnings(c.getWorkAuthorisation(), c.getWorkPermitExpiresOn(), today),
                applicationLines, placementLines, consentLines,
                activity.stream().limit(ACTIVITY_LIMIT).toList());
    }

    @Transactional
    public CandidateProfileResponse update(TenantId tenantId, UUID candidateId, UpdateCandidateProfileRequest req) {
        RecAgencyCandidate c = find(tenantId, candidateId);
        RecAgencyCandidateProfileRules.validate(c.getStatus(), req.noticePeriod(), req.workAuthorisation(), req.workPermitExpiresOn(),
                req.expectedSalary(), req.yearsExperience(), req.linkedinUrl());
        c.updateProfile(req.fullName(), req.email(), req.phone(), req.currentTitle(), req.currentEmployer(), req.skills(), req.notes(),
                req.summary(), req.city(), req.province(), req.willingToRelocate(), req.noticePeriod(), req.expectedSalary(),
                req.workAuthorisation(), req.workPermitExpiresOn(), req.highestQualification(), req.yearsExperience(), req.linkedinUrl());
        candidateRepo.save(c);
        return profile(tenantId, candidateId);
    }

    private static String stageText(String stage) {
        return switch (stage) {
            case "SUBMITTED" -> "Submitted";
            case "CLIENT_REVIEW" -> "Under client review";
            case "CLIENT_INTERVIEW" -> "Interviewing";
            case "OFFERED" -> "Offered";
            case "PLACED" -> "Placed";
            case "COMPLETED" -> "Guarantee completed";
            case "REJECTED_BY_CLIENT" -> "Turned down by client";
            case "WITHDRAWN" -> "Withdrawn";
            case "CANDIDATE_DECLINED" -> "Declined the offer";
            case "FAILED_GUARANTEE" -> "Left within the guarantee";
            default -> stage.substring(0, 1) + stage.substring(1).toLowerCase().replace('_', ' ');
        };
    }

    private RecAgencyCandidate find(TenantId tenantId, UUID id) {
        return candidateRepo.findByTenantAndId(tenantId.getValue(), id)
                .orElseThrow(() -> new ResourceNotFoundException("AgencyCandidate", id.toString()));
    }

    private CandidateResponse toResponse(RecAgencyCandidate c, boolean hasCv) {
        return new CandidateResponse(c.getId(), c.getFullName(), c.getEmail(), c.getPhone(), c.getCurrentTitle(), c.getCurrentEmployer(),
                c.getSkills(), c.getSource(), c.getCvFileName(), hasCv, c.getNotes(), c.getStatus(), c.getCreatedAt(),
                c.getCity(), c.getProvince(), c.getNoticePeriod(), c.getExpectedSalary(), c.getWorkAuthorisation(),
                c.getYearsExperience(), c.getHighestQualification());
    }
}
