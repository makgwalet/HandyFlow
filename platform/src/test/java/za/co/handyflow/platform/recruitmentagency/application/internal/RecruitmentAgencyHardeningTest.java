package za.co.handyflow.platform.recruitmentagency.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.accounting.application.AccountingFacade;
import za.co.handyflow.platform.evidence.application.EvidenceFacade;
import za.co.handyflow.platform.recruitmentagency.domain.model.*;
import za.co.handyflow.platform.recruitmentagency.domain.repository.*;
import za.co.handyflow.platform.recruitmentagency.dto.*;
import za.co.handyflow.platform.shared.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * The service-level rules added by the hardening patch: stage control, placing once, payments that cannot overpay or repeat, the CV
 * trail, and the targeted invoice lookup. Repositories are mocks; the entities are real.
 */
class RecruitmentAgencyHardeningTest {

    private final RecAgencyClientRepository clients = mock(RecAgencyClientRepository.class);
    private final RecAgencyRequisitionRepository requisitions = mock(RecAgencyRequisitionRepository.class);
    private final RecAgencyCandidateRepository candidates = mock(RecAgencyCandidateRepository.class);
    private final RecAgencyPlacementRepository placements = mock(RecAgencyPlacementRepository.class);
    private final RecAgencyPlacementStageHistoryRepository history = mock(RecAgencyPlacementStageHistoryRepository.class);
    private final RecAgencyInvoiceRepository invoices = mock(RecAgencyInvoiceRepository.class);
    private final RecAgencyPaymentRepository payments = mock(RecAgencyPaymentRepository.class);
    private final RecAgencyCvAccessLogRepository cvTrail = mock(RecAgencyCvAccessLogRepository.class);
    private final EvidenceFacade evidence = mock(EvidenceFacade.class);
    private final RecAgencySubmissionGate gate = mock(RecAgencySubmissionGate.class);

    private final TenantId tenant = TenantId.of(UUID.randomUUID());
    private final UUID user = UUID.randomUUID();
    private final UUID clientId = UUID.randomUUID(), requisitionId = UUID.randomUUID(), candidateId = UUID.randomUUID();
    private RecruitmentAgencyService service;

    @BeforeEach
    void setUp() {
        service = new RecruitmentAgencyService(mock(RecAgencyProfileRepository.class), clients, requisitions, candidates, placements, history,
                mock(TenantSequenceService.class), mock(FileStorageService.class), invoices, payments, mock(EmailService.class),
                mock(RecPortalAccessGrantRepository.class), evidence, mock(AccountingFacade.class), za.co.handyflow.platform.vat.InvoiceVatTest.OFF, cvTrail, gate,
                new za.co.handyflow.platform.recruitmentagency.application.internal.RecAgencyFeeResolver(
                        mock(za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyClientAgreementRepository.class)),
                mock(za.co.handyflow.platform.identity.TenantNumberingFacade.class));
    }

    // ── helpers ─────────────────────────────────────────────────────────────

    private RecAgencyPlacement placement() {
        RecAgencyPlacement p = RecAgencyPlacement.create(tenant.getValue(), requisitionId, candidateId, clientId);
        when(placements.findByTenantAndIdForUpdate(tenant.getValue(), p.getId())).thenReturn(Optional.of(p));
        when(placements.findByTenantAndId(tenant.getValue(), p.getId())).thenReturn(Optional.of(p));
        return p;
    }

    private RecAgencyRequisition requisition() {
        RecAgencyRequisition r = RecAgencyRequisition.create(tenant.getValue(), clientId, "REQ0001", "Accountant", null,
                null, null, null, null, null);
        when(requisitions.findByTenantAndId(eq(tenant.getValue()), any())).thenReturn(Optional.of(r));
        when(requisitions.findById(any())).thenReturn(Optional.of(r));
        return r;
    }

    private RecAgencyCandidate candidate() {
        RecAgencyCandidate c = RecAgencyCandidate.create(tenant.getValue(), "Jane Mokoena", "jane@example.com", null, null, null, null, null);
        when(candidates.findById(any())).thenReturn(Optional.of(c));
        when(candidates.findByTenantAndId(eq(tenant.getValue()), any())).thenReturn(Optional.of(c));
        return c;
    }

    private RecAgencyInvoice sentInvoice() {
        RecAgencyInvoice inv = RecAgencyInvoice.create(tenant.getValue(), clientId, UUID.randomUUID(), "RAI00001", "Placement fee",
                LocalDate.now(), LocalDate.now().plusDays(30), new BigDecimal("1000.00"), new BigDecimal("150.00"));
        inv.markSent();
        when(invoices.findByTenantAndIdForUpdate(tenant.getValue(), inv.getId())).thenReturn(Optional.of(inv));
        return inv;
    }

    private static RecordAgencyPaymentRequest pay(String amount, String key) {
        return new RecordAgencyPaymentRequest(new BigDecimal(amount), LocalDate.now(), "EFT", null, null, key);
    }

    private static void refused(Runnable action, String code) {
        assertThatThrownBy(action::run).isInstanceOf(HandyFlowException.class).hasFieldOrPropertyWithValue("errorCode", code);
    }

    // ── stage control ───────────────────────────────────────────────────────

    @Test
    void movingStraightToPlacedIsRefusedAndNothingIsSaved() {
        RecAgencyPlacement p = placement();
        refused(() -> service.advanceStage(tenant, p.getId(), new AdvanceStageRequest("PLACED", null), user), "USE_MARK_PLACED");
        verify(placements, never()).save(any());
        verify(history, never()).save(any());
        assertThat(p.getStage()).isEqualTo("SUBMITTED");
    }

    @Test
    void aMadeUpStageIsRefused() {
        RecAgencyPlacement p = placement();
        refused(() -> service.advanceStage(tenant, p.getId(), new AdvanceStageRequest("WHATEVER", null), user), "INVALID_STAGE");
        verify(placements, never()).save(any());
    }

    @Test
    void anAllowedMoveIsSavedWithItsHistory() {
        RecAgencyPlacement p = placement();
        requisition(); candidate();
        service.advanceStage(tenant, p.getId(), new AdvanceStageRequest("client_review", "CV sent"), user);
        assertThat(p.getStage()).isEqualTo("CLIENT_REVIEW");
        verify(placements).save(p);
        verify(history).save(argThat(h -> "CLIENT_REVIEW".equals(h.getToStage()) && "SUBMITTED".equals(h.getFromStage())));
    }

    // ── placing ─────────────────────────────────────────────────────────────

    @Test
    void placingTheSameCandidateTwiceIsRefusedTheSecondTime() {
        RecAgencyPlacement p = placement();
        p.markPlaced(new BigDecimal("600000"), new BigDecimal("15"), 90);
        BigDecimal feeBefore = p.getPlacementFeeAmount();
        refused(() -> service.markPlaced(tenant, p.getId(), new MarkPlacedRequest(new BigDecimal("700000")), user), "ALREADY_PLACED");
        assertThat(p.getPlacementFeeAmount()).isEqualByComparingTo(feeBefore);
        verify(clients, never()).findActiveById(any(), any());
        verify(placements, never()).save(any());
    }

    @Test
    void aWithdrawnPlacementCannotBePlaced() {
        RecAgencyPlacement p = placement();
        p.moveToStage("WITHDRAWN", "gone");
        refused(() -> service.markPlaced(tenant, p.getId(), new MarkPlacedRequest(new BigDecimal("500000")), user), "PLACEMENT_FINISHED");
    }

    @Test
    void aFilledRoleCannotTakeAPlacementAndGivesAClearRefusal() {
        RecAgencyPlacement p = placement();
        RecAgencyClient c = RecAgencyClient.create(tenant.getValue(), "Acme", null, null, new BigDecimal("15"), 90, null, null, null);
        when(clients.findActiveById(eq(tenant.getValue()), any())).thenReturn(Optional.of(c));
        requisition().markFilled();
        refused(() -> service.markPlaced(tenant, p.getId(), new MarkPlacedRequest(new BigDecimal("500000")), user), "REQUISITION_NOT_OPEN");
        verify(placements, never()).save(any());
        assertThat(p.getStage()).isEqualTo("SUBMITTED");
    }

    @Test
    void placingKeepsThePercentageActuallyUsedAndTheFee() {
        RecAgencyPlacement p = placement();
        RecAgencyClient c = RecAgencyClient.create(tenant.getValue(), "Acme", null, null, new BigDecimal("12.50"), 90, null, null, null);
        when(clients.findActiveById(eq(tenant.getValue()), any())).thenReturn(Optional.of(c));
        requisition(); candidate();
        when(placements.findByRequisition(any())).thenReturn(List.of(p));
        service.markPlaced(tenant, p.getId(), new MarkPlacedRequest(new BigDecimal("600000")), user);
        assertThat(p.getStage()).isEqualTo("PLACED");
        assertThat(p.getPlacementFeePct()).isEqualByComparingTo("12.50");
        assertThat(p.getPlacementFeeAmount()).isEqualByComparingTo("75000.00");
    }

    // ── payments ────────────────────────────────────────────────────────────

    @Test
    void aPaymentOverTheBalanceIsRefusedAndNotRecorded() {
        RecAgencyInvoice inv = sentInvoice();
        refused(() -> service.recordPayment(tenant, inv.getId(), pay("1200.00", null), user, "Sam"), "OVERPAYMENT");
        verify(payments, never()).save(any());
        assertThat(inv.getAmountPaid()).isEqualByComparingTo("0");
    }

    @Test
    void aDraftInvoiceTakesNoPayment() {
        RecAgencyInvoice inv = RecAgencyInvoice.create(tenant.getValue(), clientId, UUID.randomUUID(), "RAI00002", "Fee",
                LocalDate.now(), LocalDate.now().plusDays(30), new BigDecimal("1000.00"), BigDecimal.ZERO);
        when(invoices.findByTenantAndIdForUpdate(tenant.getValue(), inv.getId())).thenReturn(Optional.of(inv));
        refused(() -> service.recordPayment(tenant, inv.getId(), pay("100", null), user, "Sam"), "INVOICE_NOT_SENT");
        verify(payments, never()).save(any());
    }

    @Test
    void aGoodPaymentIsRecordedAndMovesTheInvoiceToPartThenPaid() {
        RecAgencyInvoice inv = sentInvoice();
        service.recordPayment(tenant, inv.getId(), pay("500.00", "k-1"), user, "Sam");
        assertThat(inv.getStatus()).isEqualTo("PARTIAL");
        service.recordPayment(tenant, inv.getId(), pay("650.00", "k-2"), user, "Sam");
        assertThat(inv.getStatus()).isEqualTo("PAID");
        verify(payments, times(2)).save(any());
        refused(() -> service.recordPayment(tenant, inv.getId(), pay("1.00", "k-3"), user, "Sam"), "ALREADY_PAID");
    }

    @Test
    void theSameKeySentAgainRecordsNothingMore() {
        RecAgencyInvoice inv = sentInvoice();
        RecAgencyPayment first = RecAgencyPayment.create(tenant.getValue(), inv.getId(), new BigDecimal("500"), LocalDate.now(), "EFT",
                null, user, "Sam", "k-1");
        when(payments.findByTenantAndIdempotencyKey(tenant.getValue(), "k-1")).thenReturn(Optional.of(first));
        AgencyInvoiceResponse again = service.recordPayment(tenant, inv.getId(), pay("500.00", "k-1"), user, "Sam");
        assertThat(again.id()).isEqualTo(inv.getId());
        verify(payments, never()).save(any());
        assertThat(inv.getAmountPaid()).isEqualByComparingTo("0");
    }

    @Test
    void aKeyAlreadyUsedOnAnotherInvoiceIsRefused() {
        RecAgencyInvoice inv = sentInvoice();
        RecAgencyPayment other = RecAgencyPayment.create(tenant.getValue(), UUID.randomUUID(), new BigDecimal("500"), LocalDate.now(),
                "EFT", null, user, "Sam", "k-1");
        when(payments.findByTenantAndIdempotencyKey(tenant.getValue(), "k-1")).thenReturn(Optional.of(other));
        refused(() -> service.recordPayment(tenant, inv.getId(), pay("500.00", "k-1"), user, "Sam"), "IDEMPOTENCY_KEY_REUSED");
    }

    @Test
    void anInvoiceWaitingForACreditNoteTakesNoPayment() {
        RecAgencyInvoice inv = sentInvoice();
        inv.flagForCreditNote("guarantee failed");
        refused(() -> service.recordPayment(tenant, inv.getId(), pay("100", null), user, "Sam"), "CREDIT_NOTE_PENDING");
    }

    @Test
    void anotherCompanysInvoiceIsNotFound() {
        UUID id = UUID.randomUUID();
        when(invoices.findByTenantAndIdForUpdate(tenant.getValue(), id)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.recordPayment(tenant, id, pay("100", null), user, "Sam")).isInstanceOf(ResourceNotFoundException.class);
        verify(payments, never()).save(any());
    }

    // ── guarantee ───────────────────────────────────────────────────────────

    @Test
    void aGuaranteeFailureLooksUpOnlyThisPlacementsInvoice() {
        RecAgencyPlacement p = placement();
        p.markPlaced(new BigDecimal("600000"), new BigDecimal("15"), 90);
        requisition(); candidate();
        RecAgencyInvoice inv = sentInvoice();
        when(invoices.findByTenantAndPlacementId(tenant.getValue(), p.getId())).thenReturn(Optional.of(inv));
        service.failGuarantee(tenant, p.getId(), "Resigned on day 40", user);
        assertThat(p.getStage()).isEqualTo("FAILED_GUARANTEE");
        assertThat(inv.isCreditNoteRequired()).isTrue();
        verify(invoices, never()).findAll();
    }

    @Test
    void aGuaranteeCannotFailOnAPlacementThatIsNotPlaced() {
        RecAgencyPlacement p = placement();
        refused(() -> service.failGuarantee(tenant, p.getId(), "x", user), "NOT_PLACED");
        verify(placements, never()).save(any());
    }

    // ── CVs ─────────────────────────────────────────────────────────────────

    @Test
    void openingACvUsesTheScopedDownloadKeepsTheRealNameAndLeavesATrail() {
        RecAgencyCandidate c = candidate();
        UUID evidenceId = UUID.randomUUID();
        c.attachCvEvidence(evidenceId, "jane-cv.docx");
        when(evidence.downloadScoped(tenant, "recruitmentagency", "Candidate", evidenceId))
                .thenReturn(new EvidenceFacade.DownloadedEvidence(new byte[]{1, 2, 3}, "jane-cv.docx",
                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document"));
        CvDownload cv = service.downloadCv(tenant, candidateId, user, "Sam Agent");
        assertThat(cv.fileName()).isEqualTo("jane-cv.docx");
        assertThat(cv.contentType()).contains("wordprocessingml");
        verify(evidence, never()).download(any(), any()); // the unscoped download is never used
        verify(cvTrail).save(argThat(l -> "DOWNLOADED".equals(l.getAction()) && user.equals(l.getUserId())
                && "Sam Agent".equals(l.getUserName()) && candidateId.equals(l.getCandidateId())));
    }

    @Test
    void aCandidateOfAnotherCompanyIsNotFoundAndLeavesNoTrail() {
        when(candidates.findByTenantAndId(tenant.getValue(), candidateId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.downloadCv(tenant, candidateId, user, "Sam")).isInstanceOf(ResourceNotFoundException.class);
        verify(evidence, never()).downloadScoped(any(), any(), any(), any());
        verify(cvTrail, never()).save(any());
    }

    // ── submitting a candidate ──────────────────────────────────────────────

    @Test
    void aSubmissionKeepsTheConsentAgreementAndCvThatWereInPlace() {
        RecAgencyRequisition r = requisition();
        RecAgencyCandidate c = candidate();
        UUID cvId = UUID.randomUUID(), consentId = UUID.randomUUID(), agreementId = UUID.randomUUID();
        c.attachCvEvidence(cvId, "cv.pdf");
        when(placements.existsByRequisitionIdAndCandidateId(any(), any())).thenReturn(false);
        when(gate.assess(any(), any(), any())).thenReturn(new RecAgencySubmissionGate.Evidence(consentId, agreementId));

        PlacementResponse out = service.submitCandidate(tenant, requisitionId, new SubmitCandidateRequest(candidateId), user);

        assertThat(out.consentOnFile()).isTrue();
        assertThat(out.agreementOnFile()).isTrue();
        verify(placements).save(argThat(p -> consentId.equals(p.getSubmissionConsentId()) && agreementId.equals(p.getSubmissionAgreementId())
                && cvId.equals(p.getSubmissionCvEvidenceId()) && user.equals(p.getSubmittedBy()) && p.getSubmittedAt() != null));
    }

    @Test
    void aSubmissionTheAgencyRulesRefuseSavesNothing() {
        requisition(); candidate();
        when(placements.existsByRequisitionIdAndCandidateId(any(), any())).thenReturn(false);
        when(gate.assess(any(), any(), any())).thenThrow(new HandyFlowException("no consent", org.springframework.http.HttpStatus.CONFLICT, "CONSENT_REQUIRED"));
        refused(() -> service.submitCandidate(tenant, requisitionId, new SubmitCandidateRequest(candidateId), user), "CONSENT_REQUIRED");
        verify(placements, never()).save(any());
        verify(history, never()).save(any());
    }

    @Test
    void aDoNotContactCandidateIsNeverSubmitted() {
        requisition();
        RecAgencyCandidate c = candidate();
        c.markDoNotContact();
        when(placements.existsByRequisitionIdAndCandidateId(any(), any())).thenReturn(false);
        refused(() -> service.submitCandidate(tenant, requisitionId, new SubmitCandidateRequest(candidateId), user), "CANDIDATE_DO_NOT_CONTACT");
        verifyNoInteractions(gate);
        verify(placements, never()).save(any());
    }
}
