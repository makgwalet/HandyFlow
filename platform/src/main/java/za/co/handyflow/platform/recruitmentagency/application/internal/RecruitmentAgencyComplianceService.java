package za.co.handyflow.platform.recruitmentagency.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.recruitmentagency.domain.model.*;
import za.co.handyflow.platform.recruitmentagency.domain.repository.*;
import za.co.handyflow.platform.recruitmentagency.dto.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Client agreements, candidate consent records, and the agency's submission settings. */
@Slf4j
@Service
@RequiredArgsConstructor
public class RecruitmentAgencyComplianceService {

    private final RecAgencyClientAgreementRepository agreementRepo;
    private final RecAgencyCandidateConsentRepository consentRepo;
    private final RecAgencyClientRepository clientRepo;
    private final RecAgencyCandidateRepository candidateRepo;
    private final RecAgencyProfileRepository profileRepo;

    // ── Agreements ───────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<AgreementResponse> listAgreements(TenantId tenantId, UUID clientId) {
        requireClient(tenantId, clientId);
        LocalDate today = LocalDate.now();
        return agreementRepo.findForClient(tenantId.getValue(), clientId).stream().map(a -> toResponse(a, today)).toList();
    }

    @Transactional
    public AgreementResponse createAgreement(TenantId tenantId, UUID clientId, AgreementRequest req, UUID userId) {
        requireClient(tenantId, clientId);
        requireValid(req);
        RecAgencyClientAgreement a = RecAgencyClientAgreement.create(tenantId.getValue(), clientId, req.agreementType(), req.title(),
                req.feePct(), req.guaranteeDays(), req.paymentTermsDays(), req.exclusive(), req.replacementTerms(),
                req.validFrom(), req.validTo(), req.signedOn(), req.signedByName(), req.notes(), userId);
        agreementRepo.save(a);
        log.info("Agreement created id={} client={} tenant={}", a.getId(), clientId, tenantId.getValue());
        return toResponse(a, LocalDate.now());
    }

    @Transactional
    public AgreementResponse updateAgreement(TenantId tenantId, UUID id, AgreementRequest req) {
        RecAgencyClientAgreement a = findAgreement(tenantId, id);
        RecAgencyAgreementRules.checkEdit(a.getStatus());
        requireValid(req);
        a.update(req.agreementType(), req.title(), req.feePct(), req.guaranteeDays(), req.paymentTermsDays(), req.exclusive(),
                req.replacementTerms(), req.validFrom(), req.validTo(), req.signedOn(), req.signedByName(), req.notes());
        agreementRepo.save(a);
        return toResponse(a, LocalDate.now());
    }

    @Transactional
    public AgreementResponse activateAgreement(TenantId tenantId, UUID id) {
        RecAgencyClientAgreement a = findAgreement(tenantId, id);
        RecAgencyAgreementRules.checkActivate(a.getStatus(), a.getValidTo(), LocalDate.now());
        a.activate();
        agreementRepo.save(a);
        log.info("Agreement activated id={} tenant={}", id, tenantId.getValue());
        return toResponse(a, LocalDate.now());
    }

    @Transactional
    public AgreementResponse terminateAgreement(TenantId tenantId, UUID id, String reason) {
        RecAgencyClientAgreement a = findAgreement(tenantId, id);
        RecAgencyAgreementRules.checkTerminate(a.getStatus());
        a.terminate(reason);
        agreementRepo.save(a);
        log.info("Agreement terminated id={} tenant={}", id, tenantId.getValue());
        return toResponse(a, LocalDate.now());
    }

    // ── Candidate consent ────────────────────────────────────────────────────

    public ConsentStatementResponse consentStatement() {
        return new ConsentStatementResponse(RecAgencyConsentRules.VERSION, RecAgencyConsentRules.STATEMENT, RecAgencyConsentRules.DEFAULT_MONTHS);
    }

    @Transactional(readOnly = true)
    public List<ConsentResponse> listConsents(TenantId tenantId, UUID candidateId) {
        requireCandidate(tenantId, candidateId);
        LocalDate today = LocalDate.now();
        return consentRepo.findForCandidate(tenantId.getValue(), candidateId).stream().map(c -> toResponse(c, today)).toList();
    }

    @Transactional
    public ConsentResponse recordConsent(TenantId tenantId, UUID candidateId, RecordConsentRequest req, UUID userId, String userName) {
        requireCandidate(tenantId, candidateId);
        LocalDate today = LocalDate.now();
        String problem = RecAgencyConsentRules.problem(req.purpose(), req.source(), req.grantedOn(), req.expiresOn(), today);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID_CONSENT");
        RecAgencyCandidateConsent c = RecAgencyCandidateConsent.record(tenantId.getValue(), candidateId, req.purpose(), req.source(),
                req.reference(), req.grantedOn(), req.expiresOn(), userId, userName);
        consentRepo.save(c);
        log.info("Consent recorded id={} candidate={} purpose={} tenant={}", c.getId(), candidateId, req.purpose(), tenantId.getValue());
        return toResponse(c, today);
    }

    @Transactional
    public ConsentResponse withdrawConsent(TenantId tenantId, UUID consentId, String reason, UUID userId) {
        RecAgencyCandidateConsent c = consentRepo.findByTenantAndId(tenantId.getValue(), consentId)
                .orElseThrow(() -> new ResourceNotFoundException("Consent", consentId.toString()));
        if (c.getWithdrawnAt() != null) {
            throw new HandyFlowException("This consent has already been withdrawn", HttpStatus.CONFLICT, "CONSENT_ALREADY_WITHDRAWN");
        }
        c.withdraw(reason, userId);
        consentRepo.save(c);
        log.info("Consent withdrawn id={} candidate={} tenant={}", consentId, c.getCandidateId(), tenantId.getValue());
        return toResponse(c, LocalDate.now());
    }

    // ── Submission settings ──────────────────────────────────────────────────

    @Transactional
    public SubmissionRulesRequest updateSubmissionRules(TenantId tenantId, SubmissionRulesRequest req) {
        RecAgencyProfile profile = profileRepo.findByTenantId(tenantId.getValue())
                .orElseThrow(() -> new HandyFlowException("Save the agency profile first", HttpStatus.CONFLICT, "PROFILE_REQUIRED"));
        profile.setSubmissionRules(req.requireSubmissionConsent(), req.requireClientAgreement());
        profileRepo.save(profile);
        log.info("Submission rules set tenant={} consent={} agreement={}", tenantId.getValue(),
                req.requireSubmissionConsent(), req.requireClientAgreement());
        return req;
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private void requireClient(TenantId tenantId, UUID clientId) {
        clientRepo.findActiveById(tenantId.getValue(), clientId)
                .orElseThrow(() -> new ResourceNotFoundException("AgencyClient", clientId.toString()));
    }

    private void requireCandidate(TenantId tenantId, UUID candidateId) {
        candidateRepo.findByTenantAndId(tenantId.getValue(), candidateId)
                .orElseThrow(() -> new ResourceNotFoundException("Candidate", candidateId.toString()));
    }

    private RecAgencyClientAgreement findAgreement(TenantId tenantId, UUID id) {
        return agreementRepo.findByTenantAndId(tenantId.getValue(), id)
                .orElseThrow(() -> new ResourceNotFoundException("Agreement", id.toString()));
    }

    private void requireValid(AgreementRequest req) {
        String problem = RecAgencyAgreementRules.problem(req.agreementType(), req.title(), req.feePct(), req.guaranteeDays(),
                req.paymentTermsDays(), req.validFrom(), req.validTo());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID_AGREEMENT");
    }

    private AgreementResponse toResponse(RecAgencyClientAgreement a, LocalDate today) {
        return new AgreementResponse(a.getId(), a.getClientId(), a.getAgreementType(), a.getTitle(), a.getStatus(), a.isInForce(today),
                a.getFeePct(), a.getGuaranteeDays(), a.getPaymentTermsDays(), a.isExclusiveMandate(), a.getReplacementTerms(),
                a.getValidFrom(), a.getValidTo(), a.getSignedOn(), a.getSignedByName(), a.getNotes(),
                a.getTerminatedAt(), a.getTerminationReason(), a.getCreatedAt(), a.getSignedFileName());
    }

    private ConsentResponse toResponse(RecAgencyCandidateConsent c, LocalDate today) {
        boolean valid = c.isValidOn(today);
        String state = c.getWithdrawnAt() != null ? "WITHDRAWN" : valid ? "VALID" : today.isAfter(c.getExpiresOn()) ? "EXPIRED" : "NOT_YET_VALID";
        return new ConsentResponse(c.getId(), c.getPurpose(), c.getSource(), c.getStatementVersion(), c.getReference(),
                c.getGrantedOn(), c.getExpiresOn(), valid, state, c.getWithdrawnAt(), c.getWithdrawalReason(),
                c.getRecordedByName(), c.getCreatedAt());
    }
}
