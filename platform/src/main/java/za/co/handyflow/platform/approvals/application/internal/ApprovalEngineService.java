package za.co.handyflow.platform.approvals.application.internal;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.LockTimeoutException;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.PessimisticLockException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.approvals.ApprovalCompletedEvent;
import za.co.handyflow.platform.approvals.ApprovalStepActedEvent;
import za.co.handyflow.platform.approvals.application.ApprovalFacade;
import za.co.handyflow.platform.approvals.application.ApproverRule;
import za.co.handyflow.platform.approvals.domain.model.ApprovalDelegation;
import za.co.handyflow.platform.approvals.domain.model.ApprovalRequest;
import za.co.handyflow.platform.approvals.domain.model.ApprovalRule;
import za.co.handyflow.platform.approvals.domain.model.ApprovalStep;
import za.co.handyflow.platform.approvals.domain.repository.ApprovalDelegationRepository;
import za.co.handyflow.platform.approvals.domain.repository.ApprovalRequestRepository;
import za.co.handyflow.platform.approvals.domain.repository.ApprovalRuleRepository;
import za.co.handyflow.platform.approvals.domain.repository.ApprovalStepRepository;
import za.co.handyflow.platform.approvals.dto.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.*;

/**
 * ApprovalEngineService — backlog 1.1. See the design doc + addendum for
 * the full rationale; this class is the implementation of that design.
 * <p>
 * JSON SHAPES this class parses/produces (the actual contract behind
 * ApprovalRule.conditions/approverChain and ApprovalRequest.metadata):
 * <pre>
 * metadata:    {"totalAmount": 15000, "department": "FINANCE"}
 *              — flat, simple values only, captured at submission time.
 *
 * conditions:  {"totalAmount": {">=": 10000}}
 *              — one comparison per field, implicit AND across fields.
 *              Supported operators: ">=" "<=" ">" "<" "==" "!=" "in"
 *              (value is a JSON array for "in"). A field named in
 *              conditions but absent from metadata never matches — you
 *              can't satisfy a condition on data that wasn't provided.
 *
 * approverChain: [
 *                  {"type":"ROLE","value":"AP_MANAGE"},
 *                  {"type":"ROLE","value":"AP_MANAGE",
 *                   "excludeActorOfPreviousStep":true,
 *                   "condition":{"totalAmount":{">=":50000}}}
 *                ]
 *              — ordered array; each entry's own "condition" (optional)
 *              is evaluated against the SAME metadata as the rule match
 *              itself — an entry with no condition is always included,
 *              one whose condition evaluates false is simply never
 *              materialized as a step. This is backlog 1.1 Q2's
 *              branching-routing mechanism (see the addendum).
 * </pre>
 * <p>
 * FIX: backlog 1.1 (Creative migration) — added submitAdHoc()/
 * actOnPublicStep()/getStepByToken(). See ApprovalFacade's own Javadoc
 * on each for the rationale. The internal actOnStep() and the new
 * actOnPublicStep() now both delegate to one shared performAction()
 * method rather than duplicating the PENDING/ordering/outcome-resolution
 * logic — the only real difference between the two paths is how the
 * acting identity is established (a logged-in user's JWT vs. a token).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ApprovalEngineService implements ApprovalFacade {

    private final ApprovalRequestRepository requestRepo;
    private final ApprovalStepRepository stepRepo;
    private final ApprovalRuleRepository ruleRepo;
    private final ApprovalDelegationRepository delegationRepo;
    private final ApplicationEventPublisher eventPublisher;
    private final ObjectMapper objectMapper = new ObjectMapper();

    /** Absent when no module has a rule of its own. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private ApproverRule approverRule;

    private static final String LOCK_WAIT = "5s";

    @PersistenceContext
    private EntityManager em;

    // ══════════════════════════════════════════════════════════════════════
    // Rule management — this module's own tenant-facing configuration
    // surface, NOT part of ApprovalFacade (see that interface's own note).
    // Called directly by ApprovalRuleController, same module.
    // ══════════════════════════════════════════════════════════════════════

    @Transactional(readOnly = true)
    public List<ApprovalRuleResponse> listRules(TenantId tenantId, String module, String entityType) {
        return ruleRepo.findByTenant(tenantId.getValue(), module, entityType)
                .stream().map(this::toRuleResponse).toList();
    }

    @Transactional
    public ApprovalRuleResponse createRule(TenantId tenantId, ApprovalRuleRequest req) {
        validateRuleJson(req.conditions(), req.approverChain());
        ApprovalRule rule = ApprovalRule.create(tenantId.getValue(), req.module(), req.entityType(),
                req.name(), req.priority(), req.conditions(),
                ApprovalRule.ApprovalMode.valueOf(req.approvalMode()), req.approverChain(), false);
        ruleRepo.save(rule);
        log.info("[Approvals] Rule created tenant={} module={} entityType={} name={}",
                tenantId, req.module(), req.entityType(), req.name());
        return toRuleResponse(rule);
    }

    @Transactional
    public ApprovalRuleResponse updateRule(TenantId tenantId, UUID id, ApprovalRuleRequest req) {
        ApprovalRule rule = ruleRepo.findByTenantAndId(tenantId.getValue(), id)
                .orElseThrow(() -> new ResourceNotFoundException("ApprovalRule", id.toString()));
        if (rule.isPlatformDefault()) {
            throw new HandyFlowException("Platform default rules cannot be edited directly — " +
                    "create your own tenant rule with a lower priority number to override it instead.",
                    HttpStatus.BAD_REQUEST, "PLATFORM_DEFAULT_IMMUTABLE");
        }
        validateRuleJson(req.conditions(), req.approverChain());
        rule.update(req.name(), req.priority(), req.conditions(),
                ApprovalRule.ApprovalMode.valueOf(req.approvalMode()), req.approverChain(), req.active());
        ruleRepo.save(rule);
        return toRuleResponse(rule);
    }

    @Transactional
    public void deactivateRule(TenantId tenantId, UUID id) {
        ApprovalRule rule = ruleRepo.findByTenantAndId(tenantId.getValue(), id)
                .orElseThrow(() -> new ResourceNotFoundException("ApprovalRule", id.toString()));
        if (rule.isPlatformDefault()) {
            throw new HandyFlowException("Platform default rules cannot be deactivated — " +
                    "create your own tenant rule with a lower priority number to override it instead.",
                    HttpStatus.BAD_REQUEST, "PLATFORM_DEFAULT_IMMUTABLE");
        }
        rule.deactivate();
        ruleRepo.save(rule);
    }

    private void validateRuleJson(String conditions, String approverChain) {
        try {
            if (conditions != null && !conditions.isBlank()) objectMapper.readTree(conditions);
            JsonNode chain = objectMapper.readTree(approverChain);
            if (!chain.isArray() || chain.isEmpty()) {
                throw new HandyFlowException("approverChain must be a non-empty JSON array",
                        HttpStatus.BAD_REQUEST, "INVALID_RULE_JSON");
            }
            for (JsonNode entry : chain) requireUsableApprover(entry);
        } catch (HandyFlowException e) {
            throw e;
        } catch (Exception e) {
            throw new HandyFlowException("conditions/approverChain must be valid JSON: " + e.getMessage(),
                    HttpStatus.BAD_REQUEST, "INVALID_RULE_JSON");
        }
    }

    /** A rule with an approver that nobody can act for leaves every request waiting for ever; one that cannot be read is skipped, and then everything is approved automatically. */
    private static void requireUsableApprover(JsonNode entry) {
        String type = entry.path("type").asText(""), value = entry.path("value").asText("").trim();
        String problem = switch (type) {
            case "ROLE" -> value.isEmpty() ? "Name the permission that may approve." : null;
            case "USER" -> isUuid(value) ? null : "Choose the person who must approve.";
            case "MANAGER_OF_SUBMITTER" -> "Approval by the manager of the person who submits is not available yet. Choose a permission or a person.";
            case "EXTERNAL_CONTACT" -> "An approval rule cannot ask somebody outside the company. Choose a permission or a person.";
            default -> "Unknown approver type \"" + type + "\". Use ROLE or USER.";
        };
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "APPROVER_NOT_AVAILABLE");
    }

    private static boolean isUuid(String s) {
        try { return UUID.fromString(s).toString().equalsIgnoreCase(s); } catch (IllegalArgumentException e) { return false; }
    }

    // ══════════════════════════════════════════════════════════════════════
    // One at a time
    // ══════════════════════════════════════════════════════════════════════

    /**
     * Holds the request until the transaction ends, and reads it again: whoever acted meanwhile is through, and what this transaction read before is old. Everything about the outcome is
     * decided after this. The lock is waited for a few seconds only, so that one slow request does not hold up others for ever; callers make no calls to the outside while they hold it
     * (emails are queued or sent on another thread).
     */
    private ApprovalRequest lock(TenantId tenantId, UUID requestId, String what, UUID whatId) {
        ApprovalRequest request = requestRepo.findById(requestId)
                .filter(r -> tenantId == null || r.getTenantId().getValue().equals(tenantId.getValue()))
                .orElseThrow(() -> new ResourceNotFoundException(what, whatId.toString()));
        em.flush();   // what this transaction changed itself must not be lost by reading again
        String before = String.valueOf(em.createNativeQuery("SELECT current_setting('lock_timeout')").getSingleResult());
        lockTimeout(LOCK_WAIT);
        try {
            em.refresh(request, LockModeType.PESSIMISTIC_WRITE);
        } catch (LockTimeoutException | PessimisticLockException e) {
            throw new HandyFlowException("Someone else is busy with this approval. Try again in a moment.", HttpStatus.CONFLICT, "APPROVAL_BUSY");
        }
        lockTimeout(before);
        return request;
    }

    private void lockTimeout(String value) { em.createNativeQuery("SELECT set_config('lock_timeout', :value, true)").setParameter("value", value).getSingleResult(); }

    /** All steps of a locked request, as they are now. */
    private List<ApprovalStep> stepsNow(ApprovalRequest locked) {
        List<ApprovalStep> steps = stepRepo.findByApprovalRequest(locked.getId());
        steps.forEach(em::refresh);
        return steps;
    }

    private static HandyFlowException clash() { return new HandyFlowException("Someone else just acted on this", HttpStatus.CONFLICT, "APPROVAL_CLASH"); }

    // ══════════════════════════════════════════════════════════════════════
    // ApprovalFacade — the cross-module contract
    // ══════════════════════════════════════════════════════════════════════

    @Override
    @Transactional
    public ApprovalRequestResponse submit(TenantId tenantId, String module, String entityType,
                                          UUID entityId, UUID submittedBy, Map<String, Object> metadata) {
        MatchedRule matched = matchRule(tenantId.getValue(), module, entityType, metadata);
        if (matched == null) {
            return autoApprove(tenantId, module, entityType, entityId, submittedBy, metadata, null, null);
        }
        List<ChainEntry> survivors = matched.chain.stream()
                .filter(entry -> entry.condition == null || evaluateConditions(entry.condition, metadata))
                .toList();
        if (survivors.isEmpty()) {
            return autoApprove(tenantId, module, entityType, entityId, submittedBy, metadata, matched.rule.getId(), null);
        }
        return materializeAndSave(tenantId, module, entityType, entityId, submittedBy, metadata,
                matched.rule.getId(), matched.rule.getApprovalMode(), survivors, null);
    }

    @Override
    @Transactional
    public ApprovalRequestResponse submitAdHoc(TenantId tenantId, String module, String entityType,
                                               UUID entityId, UUID submittedBy,
                                               ApprovalRule.ApprovalMode mode,
                                               List<ChainEntryInput> approverChain,
                                               Map<String, Object> metadata) {
        if (approverChain == null || approverChain.isEmpty()) {
            return autoApprove(tenantId, module, entityType, entityId, submittedBy, metadata, null, null);
        }
        List<ChainEntry> chain = approverChain.stream()
                .map(c -> new ChainEntry(ApprovalStep.ApproverType.valueOf(c.type()), c.value(), c.name(),
                        c.excludeActorOfPreviousStep(), null))
                .toList();
        return materializeAndSave(tenantId, module, entityType, entityId, submittedBy, metadata,
                null, mode, chain, null);
    }

    @Override
    @Transactional
    public ApprovalRequestResponse resubmit(TenantId tenantId, UUID originalRequestId,
                                            UUID submittedBy, Map<String, Object> metadata) {
        ApprovalRequest original = lock(tenantId, originalRequestId, "ApprovalRequest", originalRequestId);
        if (original.getStatus() == ApprovalRequest.Status.RESUBMITTED) throw clash();
        // FIX: backlog 1.1b — widened to also accept REJECTED, not just
        // RETURNED_FOR_CORRECTION. AP's rejected-bill resubmission flow
        // needs this: an ApprovalRequest that completed as REJECTED has
        // no path back into the system otherwise, even though nothing
        // about resubmit()'s own logic actually depends on which
        // terminal status the original request reached — markResubmitted()
        // itself has no prior-status guard at all. RETURNED_FOR_CORRECTION
        // remains supported for whatever future caller uses that status.
        if (original.getStatus() != ApprovalRequest.Status.RETURNED_FOR_CORRECTION
                && original.getStatus() != ApprovalRequest.Status.REJECTED) {
            throw new HandyFlowException("Only a request REJECTED or RETURNED_FOR_CORRECTION can be resubmitted — " +
                    "current status is " + original.getStatus(), HttpStatus.BAD_REQUEST, "NOT_RESUBMITTABLE");
        }
        original.markResubmitted();
        requestRepo.save(original);

        // Resubmission re-evaluates rules fresh — same as a normal submit(),
        // just linked back to the original via resubmittedFromId.
        MatchedRule matched = matchRule(tenantId.getValue(), original.getModule(), original.getEntityType(), metadata);
        if (matched == null) {
            return autoApprove(tenantId, original.getModule(), original.getEntityType(), original.getEntityId(),
                    submittedBy, metadata, null, original.getId());
        }
        List<ChainEntry> survivors = matched.chain.stream()
                .filter(entry -> entry.condition == null || evaluateConditions(entry.condition, metadata))
                .toList();
        if (survivors.isEmpty()) {
            return autoApprove(tenantId, original.getModule(), original.getEntityType(), original.getEntityId(),
                    submittedBy, metadata, matched.rule.getId(), original.getId());
        }
        return materializeAndSave(tenantId, original.getModule(), original.getEntityType(), original.getEntityId(),
                submittedBy, metadata, matched.rule.getId(), matched.rule.getApprovalMode(), survivors, original.getId());
    }

    private ApprovalRequestResponse autoApprove(TenantId tenantId, String module, String entityType, UUID entityId,
                                                UUID submittedBy, Map<String, Object> metadata, UUID ruleId,
                                                UUID resubmittedFromId) {
        ApprovalRequest req = ApprovalRequest.submit(tenantId, module, entityType, entityId,
                ruleId, null, submittedBy, writeJson(metadata), resubmittedFromId);
        req.complete(ApprovalRequest.Status.APPROVED);
        requestRepo.save(req);
        publishCompletion(req, "APPROVED");
        log.info("[Approvals] No gate for module={} entityType={} tenant={} — auto-approved", module, entityType, tenantId);
        return toRequestResponse(req, List.of());
    }

    private ApprovalRequestResponse materializeAndSave(TenantId tenantId, String module, String entityType,
                                                       UUID entityId, UUID submittedBy, Map<String, Object> metadata,
                                                       UUID ruleId, ApprovalRule.ApprovalMode mode,
                                                       List<ChainEntry> survivors, UUID resubmittedFromId) {
        ApprovalRequest req = ApprovalRequest.submit(tenantId, module, entityType, entityId,
                ruleId, mode, submittedBy, writeJson(metadata), resubmittedFromId);
        req.markInProgress();
        requestRepo.save(req);

        List<ApprovalStep> steps = new ArrayList<>();
        int order = 1;
        for (ChainEntry entry : survivors) {
            int stepOrder = mode == ApprovalRule.ApprovalMode.SEQUENTIAL ? order++ : 1;
            steps.add(ApprovalStep.create(req.getId(), stepOrder, entry.type, entry.value, entry.name,
                    entry.excludeActorOfPreviousStep));
        }
        stepRepo.saveAll(steps);

        log.info("[Approvals] Submitted request={} module={} entityType={} entityId={} rule={} steps={}",
                req.getId(), module, entityType, entityId, ruleId, steps.size());
        return toRequestResponse(req, steps.stream().map(this::toStepResponse).toList());
    }

    @Override
    @Transactional
    public ApprovalRequestResponse actOnStep(TenantId tenantId, UUID stepId, UUID actingUserId,
                                             List<String> actingUserAuthorities,
                                             String decision, String comment, String actorIp) {
        ApprovalStep step = stepRepo.findById(stepId)
                .orElseThrow(() -> new ResourceNotFoundException("ApprovalStep", stepId.toString()));
        ApprovalRequest request = lock(tenantId, step.getApprovalRequestId(), "ApprovalStep", stepId);
        List<ApprovalStep> steps = stepsNow(request);
        requireAuthorizedActor(tenantId, step, actingUserId, actingUserAuthorities, request.getModule());
        return performAction(request, step, steps, actingUserId, comment, actorIp, decision);
    }

    @Override
    @Transactional
    public ApprovalRequestResponse actOnPublicStep(String publicToken, String decision,
                                                   String comment, String actorIp) {
        ApprovalStep step = stepRepo.findByPublicToken(publicToken)
                .orElseThrow(() -> new HandyFlowException("Invalid or expired approval link",
                        HttpStatus.BAD_REQUEST, "INVALID_TOKEN"));
        if (step.getApproverType() != ApprovalStep.ApproverType.EXTERNAL_CONTACT) {
            throw new HandyFlowException("This step type is not actionable through a public link",
                    HttpStatus.BAD_REQUEST, "UNSUPPORTED_STEP_TYPE");
        }
        if (!step.isTokenValid()) {
            throw new HandyFlowException(
                    step.getStatus() != ApprovalStep.Status.PENDING
                            ? "This approval link has already been used"
                            : "This approval link has expired",
                    HttpStatus.BAD_REQUEST, "TOKEN_EXPIRED");
        }
        // The link was good a moment ago. If somebody used it while this waited for the lock, performAction says so.
        ApprovalRequest request = lock(null, step.getApprovalRequestId(), "ApprovalStep", step.getId());
        return performAction(request, step, stepsNow(request), null, comment, actorIp, decision);
    }

    /**
     * Shared by actOnStep() and actOnPublicStep() — the only real
     * difference between the two paths is how the acting identity was
     * established (checked by the caller before this runs); everything
     * about PENDING/ordering/exclude-previous-actor/outcome-resolution
     * is identical regardless of who or what is acting.
     */
    private ApprovalRequestResponse performAction(ApprovalRequest request, ApprovalStep step, List<ApprovalStep> allSteps,
                                                  UUID actingUserId, String comment, String actorIp,
                                                  String decision) {
        if (step.getStatus() != ApprovalStep.Status.PENDING || request.isTerminal()) {
            if (actingUserId != null && actingUserId.equals(step.getActedBy()))
                throw new HandyFlowException("You already acted on this", HttpStatus.CONFLICT, "ALREADY_ACTED");
            throw clash();
        }

        boolean ownRule = approverRule != null && approverRule.covers(request.getModule(), request.getEntityType());
        if (ownRule && "APPROVE".equalsIgnoreCase(decision)) {
            approverRule.requireMayApprove(request.getTenantId(), request.getEntityId(), actingUserId,
                    step.getApproverType() == ApprovalStep.ApproverType.ROLE ? step.getApproverValue() : null,
                    allSteps.stream().filter(s -> s.getStatus() == ApprovalStep.Status.APPROVED && s.getActedBy() != null)
                            .sorted(java.util.Comparator.comparingInt(ApprovalStep::getStepOrder)).map(ApprovalStep::getActedBy).toList());
        }

        // Finance patch F6: the submitting module can name people who must not act on any step of this request (AP names
        // the person who captured the bill), in the request metadata as "excludedActors": ["<user id>", ...].
        if (!ownRule && actingUserId != null && excludedActors(request).contains(actingUserId.toString())) {
            throw new HandyFlowException("You prepared this item, so someone else must approve it",
                    HttpStatus.FORBIDDEN, "EXCLUDED_ACTOR");
        }

        if (!ownRule && step.isExcludeActorOfPreviousStep()) {
            allSteps.stream()
                    .filter(s -> s.getStepOrder() == step.getStepOrder() - 1)
                    .findFirst()
                    .ifPresent(prev -> {
                        if (prev.getActedBy() != null && prev.getActedBy().equals(actingUserId)) {
                            throw new HandyFlowException(
                                    "A different person must give this approval — you already actioned the prior step",
                                    HttpStatus.FORBIDDEN, "SAME_APPROVER");
                        }
                    });
        }

        if (request.getApprovalMode() == ApprovalRule.ApprovalMode.SEQUENTIAL) {
            boolean earlierStepStillOpen = allSteps.stream()
                    .anyMatch(s -> s.getStepOrder() < step.getStepOrder() && s.getStatus() == ApprovalStep.Status.PENDING);
            if (earlierStepStillOpen) {
                throw new HandyFlowException("An earlier approval step is still pending",
                        HttpStatus.BAD_REQUEST, "OUT_OF_ORDER");
            }
        }

        boolean approve = "APPROVE".equalsIgnoreCase(decision);
        if (approve) {
            step.approve(actingUserId, comment, actorIp);
        } else if ("REJECT".equalsIgnoreCase(decision)) {
            step.reject(actingUserId, comment, actorIp);
        } else {
            throw new HandyFlowException("decision must be APPROVE or REJECT", HttpStatus.BAD_REQUEST, "INVALID_DECISION");
        }
        stepRepo.save(step);

        // FIX: backlog 1.1 (Creative migration) — fires for every step
        // action, not just when the whole request completes. See
        // ApprovalStepActedEvent's own Javadoc for why this exists
        // (Creative's SEQUENTIAL mode needs to know when to email the
        // next approver, which ApprovalCompletedEvent alone can't tell it).
        eventPublisher.publishEvent(ApprovalStepActedEvent.of(
                request.getTenantId(), request.getModule(), request.getEntityType(), request.getEntityId(),
                request.getId(), step.getId(), step.getStepOrder(), approve ? "APPROVED" : "REJECTED"));

        resolveRequestOutcome(request, allSteps);
        requestRepo.save(request);

        return toRequestResponse(request, allSteps.stream().map(this::toStepResponse).toList());
    }

    private void resolveRequestOutcome(ApprovalRequest request, List<ApprovalStep> steps) {
        ApprovalRule.ApprovalMode mode = request.getApprovalMode();
        boolean anyPending = steps.stream().anyMatch(s -> s.getStatus() == ApprovalStep.Status.PENDING);
        boolean allApproved = steps.stream().allMatch(s -> s.getStatus() == ApprovalStep.Status.APPROVED);
        boolean anyApproved = steps.stream().anyMatch(s -> s.getStatus() == ApprovalStep.Status.APPROVED);
        boolean anyRejected = steps.stream().anyMatch(s -> s.getStatus() == ApprovalStep.Status.REJECTED);
        boolean allRejected = steps.stream().allMatch(s -> s.getStatus() == ApprovalStep.Status.REJECTED);

        switch (mode) {
            case SEQUENTIAL, PARALLEL_ALL -> {
                if (anyRejected) {
                    request.complete(ApprovalRequest.Status.REJECTED);
                    publishCompletion(request, "REJECTED");
                } else if (!anyPending && allApproved) {
                    request.complete(ApprovalRequest.Status.APPROVED);
                    publishCompletion(request, "APPROVED");
                }
            }
            case PARALLEL_ANY_ONE -> {
                if (anyApproved) {
                    steps.stream().filter(s -> s.getStatus() == ApprovalStep.Status.PENDING)
                            .forEach(ApprovalStep::skip);
                    stepRepo.saveAll(steps);
                    request.complete(ApprovalRequest.Status.APPROVED);
                    publishCompletion(request, "APPROVED");
                } else if (!anyPending && allRejected) {
                    request.complete(ApprovalRequest.Status.REJECTED);
                    publishCompletion(request, "REJECTED");
                }
            }
        }
    }

    private void publishCompletion(ApprovalRequest request, String outcome) {
        eventPublisher.publishEvent(ApprovalCompletedEvent.of(
                request.getTenantId(), request.getModule(), request.getEntityType(),
                request.getEntityId(), request.getId(), outcome));
    }

    private void requireAuthorizedActor(TenantId tenantId, ApprovalStep step, UUID actingUserId,
                                        List<String> actingUserAuthorities, String module) {
        switch (step.getApproverType()) {
            case USER -> {
                UUID requiredUser = UUID.fromString(step.getApproverValue());
                if (requiredUser.equals(actingUserId)) return;
                boolean delegated = delegationRepo.findActiveByDelegator(tenantId.getValue(), requiredUser).stream()
                        .anyMatch(d -> d.coversToday(module) && d.getDelegateUserId().equals(actingUserId));
                if (!delegated) {
                    throw new HandyFlowException("You are not authorized to act on this approval step",
                            HttpStatus.FORBIDDEN, "NOT_AUTHORIZED");
                }
            }
            case ROLE -> {
                if (actingUserAuthorities == null || !actingUserAuthorities.contains(step.getApproverValue())) {
                    throw new HandyFlowException("You are not authorized to act on this approval step",
                            HttpStatus.FORBIDDEN, "NOT_AUTHORIZED");
                }
            }
            case MANAGER_OF_SUBMITTER, EXTERNAL_CONTACT -> throw new HandyFlowException(
                    "This step type is not actionable through this endpoint", HttpStatus.BAD_REQUEST, "UNSUPPORTED_STEP_TYPE");
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ApprovalRequestResponse> getLatestRequestForEntity(TenantId tenantId, String module,
                                                                       String entityType, UUID entityId) {
        return requestRepo.findLatestForEntity(tenantId, module, entityType, entityId)
                .map(r -> toRequestResponse(r, stepRepo.findByApprovalRequest(r.getId())
                        .stream().map(this::toStepResponse).toList()));
    }

    @Override
    @Transactional(readOnly = true)
    public List<ApprovalStepResponse> getMyPendingSteps(TenantId tenantId, UUID userId, List<String> authorities) {
        return stepRepo.findPendingForApprover(tenantId, userId.toString(), authorities == null ? List.of() : authorities)
                .stream().map(this::toStepResponse).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ApprovalRequestResponse> getRequestByStepToken(String publicToken) {
        return stepRepo.findByPublicToken(publicToken)
                .flatMap(step -> requestRepo.findById(step.getApprovalRequestId()))
                .map(r -> toRequestResponse(r, stepRepo.findByApprovalRequest(r.getId())
                        .stream().map(this::toStepResponse).toList()));
    }

    // ══════════════════════════════════════════════════════════════════════
    // Rule matching + condition evaluation
    // ══════════════════════════════════════════════════════════════════════

    private record ChainEntry(ApprovalStep.ApproverType type, String value, String name,
                              boolean excludeActorOfPreviousStep, JsonNode condition) {}

    private record MatchedRule(ApprovalRule rule, List<ChainEntry> chain) {}

    private MatchedRule matchRule(UUID tenantId, String module, String entityType, Map<String, Object> metadata) {
        List<ApprovalRule> candidates = new ArrayList<>(ruleRepo.findActiveTenantRules(tenantId, module, entityType));
        candidates.addAll(ruleRepo.findActiveGlobalRules(module, entityType));

        for (ApprovalRule rule : candidates) {
            if (evaluateConditions(rule.getConditions(), metadata)) {
                try {
                    return new MatchedRule(rule, parseChain(rule.getApproverChain()));
                } catch (Exception e) {
                    log.error("[Approvals] Rule={} has unparseable approverChain — skipping: {}", rule.getId(), e.getMessage());
                }
            }
        }
        return null;
    }

    private List<ChainEntry> parseChain(String approverChainJson) throws Exception {
        JsonNode arr = objectMapper.readTree(approverChainJson);
        List<ChainEntry> chain = new ArrayList<>();
        for (JsonNode node : arr) {
            ApprovalStep.ApproverType type = ApprovalStep.ApproverType.valueOf(node.get("type").asText());
            String value = node.has("value") ? node.get("value").asText() : null;
            String name = node.has("name") ? node.get("name").asText() : null;
            boolean exclude = node.has("excludeActorOfPreviousStep") && node.get("excludeActorOfPreviousStep").asBoolean();
            JsonNode condition = node.has("condition") ? node.get("condition") : null;
            chain.add(new ChainEntry(type, value, name, exclude, condition));
        }
        return chain;
    }

    private boolean evaluateConditions(String conditionsJson, Map<String, Object> metadata) {
        if (conditionsJson == null || conditionsJson.isBlank()) return true;
        try {
            return evaluateConditions(objectMapper.readTree(conditionsJson), metadata);
        } catch (Exception e) {
            log.error("[Approvals] Unparseable conditions JSON '{}': {}", conditionsJson, e.getMessage());
            return false;
        }
    }

    /** The "excludedActors" listed in a request's metadata (finance patch F6); empty when none or unreadable. */
    private java.util.Set<String> excludedActors(ApprovalRequest request) {
        try {
            if (request.getMetadata() == null || request.getMetadata().isBlank()) return java.util.Set.of();
            JsonNode node = objectMapper.readTree(request.getMetadata()).get("excludedActors");
            if (node == null || !node.isArray()) return java.util.Set.of();
            java.util.Set<String> out = new java.util.HashSet<>();
            node.forEach(n -> { if (n.isTextual()) out.add(n.asText()); });
            return out;
        } catch (Exception e) {
            return java.util.Set.of();
        }
    }

    private boolean evaluateConditions(JsonNode conditions, Map<String, Object> metadata) {
        if (conditions == null || conditions.isMissingNode() || conditions.isNull()) return true;
        Iterator<String> fields = conditions.fieldNames();
        while (fields.hasNext()) {
            String field = fields.next();
            if (!metadata.containsKey(field)) return false; // can't satisfy a condition on missing data
            Object actual = metadata.get(field);
            JsonNode comparison = conditions.get(field);
            Iterator<String> operators = comparison.fieldNames();
            while (operators.hasNext()) {
                String op = operators.next();
                JsonNode expected = comparison.get(op);
                if (!compare(actual, op, expected)) return false;
            }
        }
        return true;
    }

    private boolean compare(Object actual, String op, JsonNode expected) {
        if ("in".equals(op)) {
            if (!expected.isArray()) return false;
            for (JsonNode item : expected) {
                if (String.valueOf(actual).equals(item.asText())) return true;
            }
            return false;
        }
        if (actual instanceof Number actualNum) {
            double a = actualNum.doubleValue();
            double e = expected.asDouble();
            return switch (op) {
                case ">=" -> a >= e;
                case "<=" -> a <= e;
                case ">"  -> a > e;
                case "<"  -> a < e;
                case "==" -> a == e;
                case "!=" -> a != e;
                default -> false;
            };
        }
        String a = String.valueOf(actual);
        String e = expected.asText();
        return switch (op) {
            case "==" -> a.equals(e);
            case "!=" -> !a.equals(e);
            default -> false;
        };
    }

    // ══════════════════════════════════════════════════════════════════════
    // Mapping helpers
    // ══════════════════════════════════════════════════════════════════════

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value == null ? Map.of() : value);
        } catch (Exception e) {
            throw new HandyFlowException("Failed to serialize approval metadata: " + e.getMessage(),
                    HttpStatus.INTERNAL_SERVER_ERROR, "METADATA_SERIALIZATION_FAILED");
        }
    }

    private ApprovalRequestResponse toRequestResponse(ApprovalRequest r, List<ApprovalStepResponse> steps) {
        return new ApprovalRequestResponse(r.getId(), r.getModule(), r.getEntityType(), r.getEntityId(),
                r.getStatus().name(), r.getApprovalMode() != null ? r.getApprovalMode().name() : null,
                r.getSubmittedBy(), r.getSubmittedAt(), r.getCompletedAt(),
                r.getResubmittedFromId(), steps);
    }

    private ApprovalStepResponse toStepResponse(ApprovalStep s) {
        return new ApprovalStepResponse(s.getId(), s.getApprovalRequestId(), s.getStepOrder(),
                s.getApproverType().name(), s.getApproverValue(), s.getApproverName(),
                s.getStatus().name(), s.getActedBy(), s.getActedAt(), s.getComment(),
                s.getPublicToken());
    }

    private ApprovalRuleResponse toRuleResponse(ApprovalRule r) {
        return new ApprovalRuleResponse(r.getId(), r.getTenantId(), r.getModule(), r.getEntityType(),
                r.getName(), r.isActive(), r.getPriority(), r.getConditions(),
                r.getApprovalMode().name(), r.getApproverChain(), r.isPlatformDefault(),
                r.getCreatedAt(), r.getUpdatedAt());
    }
}