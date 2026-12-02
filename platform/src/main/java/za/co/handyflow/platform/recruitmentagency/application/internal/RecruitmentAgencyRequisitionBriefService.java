package za.co.handyflow.platform.recruitmentagency.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.recruitmentagency.domain.model.*;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyAdvertRules.Advert;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyAdvertRules.AdvertCheck;
import za.co.handyflow.platform.recruitmentagency.domain.repository.*;
import za.co.handyflow.platform.recruitmentagency.dto.RequisitionBriefDtos.*;
import za.co.handyflow.platform.recruitmentagency.dto.RequisitionResponse;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.TenantSequenceService;

import java.util.Optional;
import java.util.UUID;

/** Creating and editing a role with its full brief, and checking its advert wording before it goes anywhere. */
@Service
@RequiredArgsConstructor
public class RecruitmentAgencyRequisitionBriefService {

    private final RecAgencyRequisitionRepository requisitionRepo;
    private final RecAgencyClientRepository clientRepo;
    private final RecAgencyClientContactRepository contactRepo;
    private final RecAgencyProfileRepository profileRepo;
    private final RecAgencyPlacementRepository placementRepo;
    private final TenantSequenceService sequenceService;

    @Transactional
    public BriefResponse create(TenantId tenantId, BriefRequest req, String userName) {
        if (req.clientId() == null) throw new HandyFlowException("Choose the client this role is for", HttpStatus.BAD_REQUEST, "CLIENT_REQUIRED");
        RecAgencyClient client = findClient(tenantId, req.clientId());
        validate(req);
        checkHiringContact(tenantId, client.getId(), req.hiringContactId());
        String number = "REQ" + String.format("%04d", sequenceService.nextValue(tenantId, "RECRUITMENTAGENCY_REQUISITION"));
        RecAgencyRequisition r = RecAgencyRequisition.create(tenantId.getValue(), client.getId(), number, req.title().trim(), req.description(),
                req.salaryMin(), req.salaryMax(), req.location(), req.employmentType(), req.targetStartDate());
        r.applyBrief(briefOf(req));
        gate(r, req, tenantId, userName);
        requisitionRepo.save(r);
        return respond(tenantId, r, client.getTradingName());
    }

    @Transactional
    public BriefResponse update(TenantId tenantId, UUID id, BriefRequest req, String userName) {
        RecAgencyRequisition r = requisitionRepo.findByTenantAndId(tenantId.getValue(), id)
                .orElseThrow(() -> new ResourceNotFoundException("Requisition", id.toString()));
        validate(req);
        checkHiringContact(tenantId, r.getClientId(), req.hiringContactId());
        try {
            r.update(req.title().trim(), req.description(), req.salaryMin(), req.salaryMax(), req.location(), req.employmentType(),
                    req.targetStartDate(), req.notes());
        } catch (IllegalStateException e) {
            throw new HandyFlowException(e.getMessage(), HttpStatus.CONFLICT, "REQUISITION_NOT_EDITABLE");
        }
        r.applyBrief(briefOf(req));
        gate(r, req, tenantId, userName);
        requisitionRepo.save(r);
        return respond(tenantId, r, clientName(tenantId, r.getClientId()));
    }

    @Transactional(readOnly = true)
    public BriefResponse get(TenantId tenantId, UUID id) {
        RecAgencyRequisition r = requisitionRepo.findByTenantAndId(tenantId.getValue(), id)
                .orElseThrow(() -> new ResourceNotFoundException("Requisition", id.toString()));
        return respond(tenantId, r, clientName(tenantId, r.getClientId()));
    }

    /** What the checker would say about this form right now, without saving anything. */
    @Transactional(readOnly = true)
    public CheckResponse check(TenantId tenantId, BriefRequest req, UUID existingId) {
        String candidateSummary = existingId == null ? null : requisitionRepo.findByTenantAndId(tenantId.getValue(), existingId)
                .map(RecAgencyRequisition::getCandidateSummary).orElse(null);
        Advert advert = advertOf(req, candidateSummary, hasPea(tenantId));
        return new CheckResponse(RecAgencyAdvertRules.check(advert), RecAgencyAdvertRules.advertText(advert, agencyName(tenantId), pea(tenantId)));
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private void validate(BriefRequest req) {
        RecAgencyAdvertRules.validate(req.employmentType(), req.salaryMin(), req.salaryMax(), req.salaryPeriod(), req.workArrangement(),
                req.contractMonths(), headcount(req), req.probationMonths());
    }

    private void checkHiringContact(TenantId tenantId, UUID clientId, UUID contactId) {
        if (contactId != null && contactRepo.findForClientById(tenantId.getValue(), clientId, contactId).isEmpty()) {
            throw new HandyFlowException("That person is not a contact of this client", HttpStatus.BAD_REQUEST, "CONTACT_NOT_FOUND");
        }
    }

    /** Flagged wording is not saved unless a person accepts it, and who accepted is recorded. Clean wording clears an earlier acceptance. */
    private void gate(RecAgencyRequisition r, BriefRequest req, TenantId tenantId, String userName) {
        AdvertCheck check = RecAgencyAdvertRules.check(advertOf(r, hasPea(tenantId)));
        if (!check.hasBlocks()) {
            r.clearWordingConfirmation();
            return;
        }
        if (!req.wordingConfirmed()) {
            String first = check.findings().stream().filter(f -> "BLOCK".equals(f.level())).findFirst().map(RecAgencyAdvertRules.Finding::text).orElse("");
            throw new HandyFlowException("This advert has wording that may be unlawful. " + first
                    + " Change it, or confirm you have checked it.", HttpStatus.UNPROCESSABLE_ENTITY, "ADVERT_WORDING");
        }
        r.recordWordingConfirmation(userName);
    }

    private BriefResponse respond(TenantId tenantId, RecAgencyRequisition r, String clientName) {
        Advert advert = advertOf(r, hasPea(tenantId));
        RequisitionResponse core = new RequisitionResponse(r.getId(), r.getClientId(), clientName, r.getRequisitionNumber(), r.getTitle(),
                r.getDescription(), r.getSalaryMin(), r.getSalaryMax(), r.getLocation(), r.getEmploymentType(), r.getStatus(),
                r.getTargetStartDate(), r.getNotes(), placementRepo.findByRequisition(r.getId()).size(), r.getCreatedAt());
        return new BriefResponse(core, briefOf(r), RecAgencyAdvertRules.check(advert), r.getWordingConfirmedBy(), r.getWordingConfirmedAt(),
                RecAgencyAdvertRules.advertText(advert, agencyName(tenantId), pea(tenantId)));
    }

    private static int headcount(BriefRequest req) {
        return req.headcount() == null ? 1 : req.headcount();
    }

    private static RecAgencyRequisitionBrief briefOf(BriefRequest q) {
        return new RecAgencyRequisitionBrief(q.requirements(), q.mustHaveSkills(), q.niceToHaveSkills(), q.minExperienceYears(),
                q.minQualification(), q.salaryPeriod(), q.benefits(), q.workArrangement(), q.province(), q.contractMonths(), headcount(q),
                q.hiringContactId(), q.closingDate(), q.probationMonths(), q.reportsTo(), q.workHours(), q.designatedGroupPreference(),
                q.eeStatement(), q.inherentRequirements(), q.vettingChecks(), q.foreignNationalsConsidered() == null || q.foreignNationalsConsidered());
    }

    private static RecAgencyRequisitionBrief briefOf(RecAgencyRequisition r) {
        return new RecAgencyRequisitionBrief(r.getRequirements(), r.getMustHaveSkills(), r.getNiceToHaveSkills(), r.getMinExperienceYears(),
                r.getMinQualification(), r.getSalaryPeriod(), r.getBenefits(), r.getWorkArrangement(), r.getProvince(), r.getContractMonths(),
                r.getHeadcount(), r.getHiringContactId(), r.getClosingDate(), r.getProbationMonths(), r.getReportsTo(), r.getWorkHours(),
                r.isDesignatedGroupPreference(), r.getEeStatement(), r.getInherentRequirements(), r.getVettingChecks(), r.isForeignNationalsConsidered());
    }

    private static Advert advertOf(RecAgencyRequisition r, boolean pea) {
        return new Advert(r.getTitle(), r.getDescription(), r.getRequirements(), r.getMustHaveSkills(), r.getNiceToHaveSkills(), r.getBenefits(),
                r.getCandidateSummary(), r.getEeStatement(), r.getInherentRequirements(), r.getVettingChecks(), r.getEmploymentType(),
                r.getSalaryMin(), r.getSalaryMax(), r.getContractMonths(), r.getHeadcount(), r.getWorkArrangement(), r.getLocation(),
                r.getHiringContactId() != null, r.getClosingDate(), r.getTargetStartDate(), r.getMinExperienceYears(), r.getMinQualification(),
                r.getWorkHours(), r.isDesignatedGroupPreference(), r.isForeignNationalsConsidered(), pea);
    }

    private static Advert advertOf(BriefRequest q, String candidateSummary, boolean pea) {
        return new Advert(q.title(), q.description(), q.requirements(), q.mustHaveSkills(), q.niceToHaveSkills(), q.benefits(), candidateSummary,
                q.eeStatement(), q.inherentRequirements(), q.vettingChecks(), q.employmentType(), q.salaryMin(), q.salaryMax(), q.contractMonths(),
                headcount(q), q.workArrangement(), q.location(), q.hiringContactId() != null, q.closingDate(), q.targetStartDate(),
                q.minExperienceYears(), q.minQualification(), q.workHours(), q.designatedGroupPreference(),
                q.foreignNationalsConsidered() == null || q.foreignNationalsConsidered(), pea);
    }

    private RecAgencyClient findClient(TenantId tenantId, UUID id) {
        return clientRepo.findActiveById(tenantId.getValue(), id).orElseThrow(() -> new ResourceNotFoundException("AgencyClient", id.toString()));
    }

    private String clientName(TenantId tenantId, UUID clientId) {
        return clientRepo.findActiveById(tenantId.getValue(), clientId).map(RecAgencyClient::getTradingName).orElse("Unknown");
    }

    private Optional<RecAgencyProfile> profile(TenantId tenantId) {
        return profileRepo.findByTenantId(tenantId.getValue());
    }

    private boolean hasPea(TenantId tenantId) {
        return pea(tenantId) != null;
    }

    private String pea(TenantId tenantId) {
        return profile(tenantId).map(RecAgencyProfile::getPeaRegistrationNumber).filter(s -> !s.isBlank()).orElse(null);
    }

    private String agencyName(TenantId tenantId) {
        return profile(tenantId).map(RecAgencyProfile::getAgencyName).orElse(null);
    }
}
