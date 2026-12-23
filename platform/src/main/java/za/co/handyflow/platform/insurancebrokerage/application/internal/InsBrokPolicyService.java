package za.co.handyflow.platform.insurancebrokerage.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.insurancebrokerage.domain.model.InsBrokPolicy;
import za.co.handyflow.platform.insurancebrokerage.domain.repository.InsBrokPolicyRepository;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokRules;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * CRUD, search/filter, the renewal-chain lookup, and every lifecycle
 * transition for {@code InsBrokPolicy} — see that entity's own Javadoc
 * for the full QUOTE -&gt; BOUND -&gt; ACTIVE / renewal state machine.
 * <p>
 * This is the ONLY caller of {@code InsBrokCommissionInvoiceService
 * .issueForPolicy()} — activate() and renew() are the two paths that
 * bring a policy row to ACTIVE, and both call it right after the status
 * transition commits its own state, keeping "when does commission get
 * generated" in exactly one place per the class's own design note.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InsBrokPolicyService {

    private final InsBrokPolicyRepository repository;
    private final InsBrokCommissionInvoiceService commissionInvoiceService;
    private final InsBrokNumberGenerator numberGenerator;
    private final InsBrokClientService clientService;
    private final InsBrokInsurerService insurerService;
    private final InsBrokSettingsService settingsService;
    private final InsBrokHistoryService history;
    private final InsBrokPolicySplitService splits;
    private final InsBrokExpectedCommissionService expectedCommissionService;
    private final InsBrokAccessService access;

    @Transactional(readOnly = true)
    public InsBrokPolicy get(TenantId tenantId, UUID id) {
        return findActive(tenantId, id);
    }

    @Transactional(readOnly = true)
    public Page<InsBrokPolicy> listForClient(TenantId tenantId, UUID clientId, Pageable pageable) {
        access.requireClient(tenantId, clientId);
        return repository.findByClient(tenantId.getValue(), clientId, pageable);
    }

    @Transactional(readOnly = true)
    public Page<InsBrokPolicy> search(TenantId tenantId, String status, String lineOfBusiness, String search,
                                       Pageable pageable) {
        InsBrokAccessService.ClientScope s = access.scope(tenantId);
        return !s.limited() ? repository.search(tenantId.getValue(), status, lineOfBusiness, search, pageable)
                : repository.searchInScope(tenantId.getValue(), s.useAdviser(), s.adviserParam(), s.useBranch(), s.branchParam(), status, lineOfBusiness, search, pageable);
    }

    @Transactional(readOnly = true)
    public List<InsBrokPolicy> renewalChain(TenantId tenantId, UUID policyId) {
        // The whole history, oldest term first: walk back to the first term, then read forward (BRK-09).
        findActive(tenantId, policyId);
        UUID root = InsBrokRules.chainRoot(policyId, id -> repository.findByTenantAndId(tenantId.getValue(), id)
                .map(InsBrokPolicy::getRenewalOfPolicyId).orElse(null));
        List<InsBrokPolicy> chain = new java.util.ArrayList<>();
        UUID next = root;
        for (int i = 0; i < InsBrokRules.MAX_CHAIN && next != null; i++) {
            InsBrokPolicy p = repository.findByTenantAndId(tenantId.getValue(), next).orElse(null);
            if (p == null) break;
            chain.add(p);
            List<InsBrokPolicy> later = repository.findRenewalChain(tenantId.getValue(), p.getId());
            final UUID current = p.getId();
            next = later.stream().filter(l -> current.equals(l.getRenewalOfPolicyId())).map(InsBrokPolicy::getId).findFirst().orElse(null);
        }
        return chain;
    }

    @Transactional
    public InsBrokPolicy createQuote(TenantId tenantId, UUID clientId, UUID insurerId, String quoteReference,
                                      String lineOfBusiness, String assetType, String assetReference,
                                      BigDecimal sumInsured, BigDecimal premiumAmount, String premiumFrequency,
                                      BigDecimal excessAmount, BigDecimal commissionRatePct, LocalDate startDate,
                                      LocalDate expiryDate, String notes) {
        InsBrokRules.requirePolicy(lineOfBusiness, premiumFrequency, sumInsured, premiumAmount, excessAmount,
                commissionRatePct, startDate, expiryDate);
        requireOwnClientAndInsurer(tenantId, clientId, insurerId);
        InsBrokPolicy policy = InsBrokPolicy.createQuote(tenantId.getValue(), clientId, insurerId,
                quoteReference != null ? quoteReference : numberGenerator.nextPolicyReference(tenantId),
                lineOfBusiness, assetType, assetReference, sumInsured, premiumAmount, premiumFrequency, excessAmount,
                commissionRatePct, startDate, expiryDate, notes);
        InsBrokPolicy saved = repository.save(policy);
        history.record(tenantId, "POLICY", saved.getId(), "QUOTE_CREATED", "Quote created");
        return saved;
    }

    @Transactional
    public InsBrokPolicy update(TenantId tenantId, UUID id, UUID insurerId, String lineOfBusiness, String assetType,
                                 String assetReference, BigDecimal sumInsured, BigDecimal premiumAmount,
                                 String premiumFrequency, BigDecimal excessAmount, BigDecimal commissionRatePct,
                                 LocalDate startDate, LocalDate expiryDate, String notes) {
        InsBrokRules.requirePolicy(lineOfBusiness, premiumFrequency, sumInsured, premiumAmount, excessAmount,
                commissionRatePct, startDate, expiryDate);
        InsBrokPolicy policy = findActive(tenantId, id);
        if (!insurerId.equals(policy.getInsurerId())) insurerService.findActive(tenantId, insurerId);
        java.util.Map<String, Object> before = snapshot(policy);
        policy.update(insurerId, lineOfBusiness, assetType, assetReference, sumInsured, premiumAmount,
                premiumFrequency, excessAmount, commissionRatePct, startDate, expiryDate, notes);
        InsBrokPolicy saved = repository.save(policy);
        history.record(tenantId, "POLICY", saved.getId(), "UPDATED",
                InsBrokRules.changeSummary(before, snapshot(saved), true));
        return saved;
    }

    @Transactional
    public InsBrokPolicy bind(TenantId tenantId, UUID id, String policyNumber) {
        InsBrokPolicy policy = findActive(tenantId, id);
        policy.bind(policyNumber);
        InsBrokPolicy saved = repository.save(policy);
        history.record(tenantId, "POLICY", saved.getId(), "BOUND", "Bound as policy " + saved.getPolicyNumber());
        return saved;
    }

    /** Activates the policy and immediately issues the one commission invoice for this term. */
    @Transactional
    public InsBrokPolicy activate(TenantId tenantId, UUID id) {
        InsBrokPolicy policy = findActive(tenantId, id);
        policy.activate();
        policy = repository.save(policy);
        issueCommission(tenantId, policy);
        history.record(tenantId, "POLICY", policy.getId(), "ACTIVATED", "Activated");
        return policy;
    }

    @Transactional
    public InsBrokPolicy markLapsed(TenantId tenantId, UUID id) {
        InsBrokPolicy policy = findActive(tenantId, id);
        policy.markLapsed();
        InsBrokPolicy saved = repository.save(policy);
        history.record(tenantId, "POLICY", saved.getId(), "LAPSED", "Marked as lapsed");
        return saved;
    }

    @Transactional
    public InsBrokPolicy reinstate(TenantId tenantId, UUID id) {
        InsBrokPolicy policy = findActive(tenantId, id);
        policy.reinstate();
        InsBrokPolicy saved = repository.save(policy);
        history.record(tenantId, "POLICY", saved.getId(), "REINSTATED", "Reinstated");
        return saved;
    }

    @Transactional
    public InsBrokPolicy cancel(TenantId tenantId, UUID id, String reason) {
        InsBrokPolicy policy = findActive(tenantId, id);
        policy.cancel(reason);
        InsBrokPolicy saved = repository.save(policy);
        expectedCommissionService.voidForPolicy(tenantId, saved.getId());
        // Only when the company has switched it on: credit what is still owing on the policy's sent invoices (the same credit note as a manual one).
        int credited = settingsService.creditOnCancel(tenantId) ? commissionInvoiceService.creditOpenBalancesForPolicy(tenantId, saved.getId(), InsBrokAccessService.currentUser()) : 0;
        history.record(tenantId, "POLICY", saved.getId(), "CANCELLED", "Cancelled" + (reason == null || reason.isBlank() ? "" : ": " + reason.trim())
                + (credited > 0 ? " (" + credited + " credit " + (credited == 1 ? "note" : "notes") + " raised)" : ""));
        return saved;
    }

    /**
     * Creates the next term directly in ACTIVE (continuation of existing
     * cover — no re-quoting), marks the old row RENEWED, and issues the
     * renewal term's own commission invoice via the same activate()-time
     * hook path (called explicitly here since the new row is created
     * already-ACTIVE rather than going through bind()/activate()).
     */
    @Transactional
    public InsBrokPolicy renew(TenantId tenantId, UUID id, String policyNumber, BigDecimal sumInsured,
                                BigDecimal premiumAmount, LocalDate startDate, LocalDate expiryDate) {
        InsBrokRules.requireRenewal(sumInsured, premiumAmount, startDate, expiryDate);
        InsBrokPolicy current = findActive(tenantId, id);
        if (!List.of("ACTIVE", "LAPSED").contains(current.getStatus())) {
            throw new IllegalStateException("Only an ACTIVE or LAPSED policy can be renewed (current status: "
                    + current.getStatus() + ")");
        }

        BigDecimal carriedSumInsured = sumInsured != null ? sumInsured : current.getSumInsured();
        InsBrokPolicy renewal = InsBrokPolicy.createRenewalTerm(current, policyNumber, carriedSumInsured,
                premiumAmount, startDate, expiryDate);
        renewal = repository.save(renewal);

        current.markRenewed();
        repository.save(current);
        splits.copy(tenantId, current.getId(), renewal.getId());

        issueCommission(tenantId, renewal);
        history.record(tenantId, "POLICY", renewal.getId(), "RENEWED", "Renewed from policy " + current.getPolicyNumber());
        history.record(tenantId, "POLICY", current.getId(), "RENEWED_AS", "Renewed as policy " + renewal.getPolicyNumber());

        log.info("[InsuranceBrokerage] Policy {} renewed as {} tenant={} client={}",
                current.getId(), renewal.getId(), tenantId.getValue(), current.getClientId());
        return renewal;
    }

    /**
     * At activation or renewal: record what the insurer is expected to pay, and raise the client commission invoice unless
     * this company has turned that off (it is on by default, as it always was).
     */
    private void issueCommission(TenantId tenantId, InsBrokPolicy policy) {
        if (!InsBrokRules.hasPremium(policy.getPremiumAmount())) {
            // Nothing to take commission on: no expected commission, no invoice and no ledger entry. The policy still activates.
            history.record(tenantId, "POLICY", policy.getId(), "NO_INVOICE", "No commission invoice raised: the premium is zero or not entered");
            return;
        }
        expectedCommissionService.recordForPolicy(tenantId, policy);
        if (settingsService.clientInvoiceOnActivation(tenantId)) {
            commissionInvoiceService.issueForPolicy(tenantId, policy);
        }
    }

    /** The details whose change is worth recording, with plain labels. Money, dates and codes only. */
    private static java.util.Map<String, Object> snapshot(InsBrokPolicy p) {
        java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
        m.put("insurer", p.getInsurerId());
        m.put("cover", p.getLineOfBusiness());
        m.put("sum insured", p.getSumInsured());
        m.put("premium", p.getPremiumAmount());
        m.put("premium frequency", p.getPremiumFrequency());
        m.put("excess", p.getExcessAmount());
        m.put("commission rate", p.getCommissionRatePct());
        m.put("start date", p.getStartDate());
        m.put("end date", p.getExpiryDate());
        return m;
    }

    /** A new quote's client and insurer must belong to this company, and be switched on (BRK-07). */
    private void requireOwnClientAndInsurer(TenantId tenantId, UUID clientId, UUID insurerId) {
        access.requireClient(tenantId, clientId);
        if (!clientService.findActive(tenantId, clientId).isActive()) {
            throw new IllegalArgumentException("This client is switched off. Switch it on before adding a quote.");
        }
        if (!insurerService.findActive(tenantId, insurerId).isActive()) {
            throw new IllegalArgumentException("This insurer is switched off. Switch it on before adding a quote.");
        }
    }

    private InsBrokPolicy findActive(TenantId tenantId, UUID id) {
        InsBrokPolicy policy = repository.findByTenantAndId(tenantId.getValue(), id)
                .orElseThrow(() -> new ResourceNotFoundException("InsBrokPolicy", id.toString()));
        access.requireClient(tenantId, policy.getClientId());
        return policy;
    }
}
