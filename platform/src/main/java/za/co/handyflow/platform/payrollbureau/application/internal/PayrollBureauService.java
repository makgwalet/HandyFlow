package za.co.handyflow.platform.payrollbureau.application.internal;

import za.co.handyflow.platform.shared.InvoiceVat;
import lombok.RequiredArgsConstructor;
import za.co.handyflow.platform.identity.TenantNumberingFacade;
import za.co.handyflow.platform.payrollbureau.domain.rules.NotificationRules;
import za.co.handyflow.platform.payrollbureau.domain.rules.PayeAveragingRules;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.accounting.application.AccountingFacade;
import za.co.handyflow.platform.accounting.application.PostingKeys;
import za.co.handyflow.platform.accounting.dto.CreateJournalEntryRequest;
import za.co.handyflow.platform.accounting.dto.JournalEntryResponse;
import za.co.handyflow.platform.payrollbureau.domain.model.*;
import za.co.handyflow.platform.payrollbureau.domain.repository.*;
import za.co.handyflow.platform.payrollbureau.domain.rules.DeliveryRules;
import za.co.handyflow.platform.payrollbureau.domain.rules.FeeRules;
import za.co.handyflow.platform.payrollbureau.domain.rules.PayComponentRules;
import za.co.handyflow.platform.payrollbureau.domain.rules.RunLifecycleRules;
import za.co.handyflow.platform.payrollbureau.domain.rules.RunReviewRules;
import za.co.handyflow.platform.payrollbureau.domain.rules.PayPeriodRules;
import za.co.handyflow.platform.payrollbureau.dto.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Foundation layer only — practice profile and client portfolio CRUD.
 * Payroll core (running actual pay runs), SARS deadline generation,
 * employee document management, and bureau billing are separate,
 * later services — see the module's own package-info.java for the
 * full planned layer list and what's not built yet.
 * <p>
 * FIX: backlog 1.6 — generateFeeNote()/recordPayment() now post to the
 * general ledger via AccountingFacade. The field/imports/account-code
 * constants were already present from an earlier pass; this completes
 * it by actually wiring the posting calls into both methods.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PayrollBureauService {

    private final PayBureauProfileRepository profileRepo;
    private final PayClientRepository clientRepo;
    private final PayRunRepository payRunRepo;
    private final PayslipRepository payslipRepo;
    private final PayrollBureauEngine engine;
    private final PayEmployeeRepository employeeRepo;
    private final za.co.handyflow.platform.shared.TenantSequenceService sequenceService;
    private final PayDeadlineRepository deadlineRepo;
    private final PayDeadlineEngine deadlineEngine;
    private final PayEmployeeDocumentRepository documentRepo;
    private final za.co.handyflow.platform.shared.FileStorageService fileStorageService;
    private final PayFeeNoteRepository feeNoteRepo;
    private final PayFeeNoteLineRepository feeNoteLineRepo;
    private final PayPaymentRepository paymentRepo;
    private final za.co.handyflow.platform.shared.EmailService emailService;
    private final PayPortalAccessGrantRepository portalGrantRepo;
    private final PayBureauPayslipPdfGenerator payslipPdfGenerator;
    private final PayDesignService designService;
    private final PayLeaveService leaveService;
    private final PayClientNotificationService clientNotices;
    private final za.co.handyflow.platform.evidence.application.EvidenceFacade evidenceFacade;
    private final AccountingFacade accountingFacade;

    // Module seam step 2 (SEAM-02): skip ledger postings for a tenant without Accounting once handyflow.seams.skip
    // includes "accounting". Not final, so the constructor (and tests that call it) are unchanged.
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.billing.Seams seams;
    private final InvoiceVat vat;
    private final PayEmployeeChangeService changeService;
    private final PayslipDeliveryRepository deliveryRepo;
    private final PayGroupService groupService;
    private final PayComponentService componentService;
    private final PayslipLineRepository payslipLineRepo;
    private final PayClientChargeRepository chargeRepo;
    private final TenantNumberingFacade numbering;

    @Value("${app.frontend.url:http://localhost:5173}")
    private String frontendUrl;

    private static final String AR_ACCOUNT_CODE      = "1100";
    private static final String REVENUE_ACCOUNT_CODE = "4000";
    private static final String VAT_ACCOUNT_CODE      = "2100";

    // ── Practice profile ─────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public BureauProfileResponse getProfile(TenantId tenantId) {
        PayBureauProfile profile = profileRepo.findByTenantId(tenantId.getValue())
                .orElseThrow(() -> new ResourceNotFoundException("BureauProfile", tenantId.getValue().toString()));
        return toProfileResponse(profile);
    }

    @Transactional
    public BureauProfileResponse upsertProfile(TenantId tenantId, UpdateBureauProfileRequest req) {
        PayBureauProfile profile = profileRepo.findByTenantId(tenantId.getValue())
                .orElseGet(() -> PayBureauProfile.create(tenantId.getValue(), req.firmName()));
        profile.update(req.firmName(), req.registrationNumber(), req.sdlNumber(),
                req.email(), req.phone(), req.physicalAddress(), req.logoUrl());
        profileRepo.save(profile);
        log.info("Bureau profile upserted tenant={} firmName={}", tenantId.getValue(), req.firmName());
        return toProfileResponse(profile);
    }

    // ── Client portfolio ──────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Page<PayClientResponse> getClients(TenantId tenantId, Pageable pageable) {
        return clientRepo.findAllActive(tenantId.getValue(), pageable).map(this::toClientResponse);
    }

    @Transactional(readOnly = true)
    public PayClientResponse getClient(TenantId tenantId, UUID id) {
        return toClientResponse(findActiveClient(tenantId, id));
    }

    @Transactional
    public PayClientResponse createClient(TenantId tenantId, CreatePayClientRequest req) {
        PayClient client = PayClient.create(tenantId.getValue(), req.tradingName(), req.registrationNumber(),
                req.payeReference(), req.uifReference(), req.sdlReference(),
                req.payFrequency(), req.payDay(), req.contactName(), req.contactEmail(), req.contactPhone());
        // FIX: req.address() existed on the DTO but was never actually
        // used anywhere — the address field would silently never save
        // regardless of what the frontend sent. Caught while wiring the
        // logo/address feature, not something separately reported.
        client.setAddress(req.address());
        clientRepo.save(client);
        log.info("Payroll bureau client created tenant={} client={}", tenantId.getValue(), req.tradingName());
        return toClientResponse(client);
    }

    @Transactional
    public PayClientResponse updateClient(TenantId tenantId, UUID id, CreatePayClientRequest req) {
        PayClient client = findActiveClient(tenantId, id);
        client.update(req.tradingName(), req.contactName(), req.contactEmail(),
                req.contactPhone(), req.payFrequency(), req.payDay(), null);
        // Same fix as createClient() above — address() was captured by
        // the DTO but never applied to the entity on update either.
        client.setAddress(req.address());
        clientRepo.save(client);
        return toClientResponse(client);
    }

    @Transactional
    public PayClientResponse offboardClient(TenantId tenantId, UUID id) {
        PayClient client = findActiveClient(tenantId, id);
        if ("OFFBOARDED".equals(client.getStatus())) {
            throw new HandyFlowException("Client is already offboarded", HttpStatus.BAD_REQUEST, "ALREADY_OFFBOARDED");
        }
        client.offboard();
        clientRepo.save(client);
        log.info("Payroll bureau client offboarded tenant={} client={}", tenantId.getValue(), id);
        return toClientResponse(client);
    }

    @Transactional
    public PayClientResponse reactivateClient(TenantId tenantId, UUID id) {
        PayClient client = findActiveClient(tenantId, id);
        client.reactivate();
        clientRepo.save(client);
        return toClientResponse(client);
    }

    @Transactional
    public void deleteClient(TenantId tenantId, UUID id) {
        PayClient client = findActiveClient(tenantId, id);
        client.softDelete();
        clientRepo.save(client);
        log.info("Payroll bureau client deleted tenant={} client={}", tenantId.getValue(), id);
    }

    @Transactional(readOnly = true)
    public List<PayEmployeeResponse> getEmployees(TenantId tenantId, UUID payClientId) {
        requireClientOwnership(tenantId, payClientId);
        java.util.Set<UUID> pending = changeService.pendingEmployeeIds(tenantId, payClientId);
        return employeeRepo.findActiveByClient(payClientId).stream()
                .map(e -> toEmployeeResponse(e, pending.contains(e.getId()))).toList();
    }

    @Transactional
    public PayEmployeeResponse createEmployee(TenantId tenantId, UUID payClientId,
                                              CreatePayEmployeeRequest req) {
        requireClientOwnership(tenantId, payClientId);
        String number = "EMP" + String.format("%04d",
                sequenceService.nextValue(tenantId, "PAYROLLBUREAU_EMPLOYEE:" + payClientId));
        PayEmployee emp = PayEmployee.create(tenantId.getValue(), payClientId, number,
                req.firstName(), req.lastName(), req.startDate(), req.grossSalary());
        emp.setIdNumber(req.idNumber());
        emp.setDateOfBirth(req.dateOfBirth());
        emp.setEmail(req.email());
        emp.setTaxNumber(req.taxNumber());
        emp.setPhone(req.phone());
        emp.setTravelAllowance(req.travelAllowance() != null ? req.travelAllowance() : java.math.BigDecimal.ZERO);
        emp.setPensionContribution(req.pensionContribution() != null ? req.pensionContribution() : java.math.BigDecimal.ZERO);
        emp.setMedicalAidContribution(req.medicalAidContribution() != null ? req.medicalAidContribution() : java.math.BigDecimal.ZERO);
        emp.setBankDetails(req.bankName(), req.bankAccountNumber(), req.bankBranchCode());
        employeeRepo.save(emp);
        log.info("Payroll bureau employee created tenant={} client={} employee={}",
                tenantId.getValue(), payClientId, number);
        return toEmployeeResponse(emp, false);
    }


    @Transactional(readOnly = true)
    public Page<PayRunResponse> getPayRuns(TenantId tenantId, UUID payClientId, Pageable pageable) {
        requireClientOwnership(tenantId, payClientId);
        return payRunRepo.findByClient(tenantId.getValue(), payClientId, pageable).map(this::toPayRunResponse);
    }

    @Transactional
    public PayRunResponse createPayRun(TenantId tenantId, UUID payClientId, CreatePayRunRequest req) {
        requireClientOwnership(tenantId, payClientId);

        PayGroup group = req.payGroupId() == null ? null : groupService.load(tenantId, req.payGroupId());
        if (group != null && (!group.getPayClientId().equals(payClientId) || !group.isActive())) {
            throw new HandyFlowException("That pay group is not available for this client.",
                    HttpStatus.BAD_REQUEST, "INVALID_PAY_GROUP");
        }
        boolean overlaps = payRunRepo.findByClient(tenantId.getValue(), payClientId, Pageable.unpaged()).stream()
                .filter(existing -> java.util.Objects.equals(existing.getPayGroupId(), req.payGroupId()))
                .anyMatch(existing -> !existing.getPeriodEnd().isBefore(req.periodStart())
                        && !existing.getPeriodStart().isAfter(req.periodEnd()));
        if (overlaps) {
            throw new HandyFlowException(
                    "A pay run already exists covering this period", HttpStatus.CONFLICT, "PERIOD_OVERLAP");
        }

        if (req.periodEnd().isBefore(req.periodStart())) {
            throw new HandyFlowException(
                    "Period end cannot be before period start", HttpStatus.BAD_REQUEST, "INVALID_PERIOD");
        }

        // SA tax year runs Mar-Feb. A run without a group keeps the rule it always had (tax year of the period start,
        // as the year the period starts in); a group's run takes it from the pay date, the way SARS taxes pay when it is paid.
        int taxYear = req.periodStart().getMonthValue() >= 3
                ? req.periodStart().getYear() : req.periodStart().getYear() - 1;
        if (group != null) {
            String periodProblem = PayPeriodRules.periodProblem(group.getFrequency(), group.getAnchorDate(),
                    req.periodStart(), req.periodEnd());
            if (periodProblem != null) throw new HandyFlowException(periodProblem, HttpStatus.BAD_REQUEST, "INVALID_PERIOD");
            taxYear = PayPeriodRules.taxYearOfPayDate(req.payDate());
        }
        String number = "PR" + String.format("%05d",
                sequenceService.nextValue(tenantId, "PAYROLLBUREAU_PAYRUN:" + payClientId));

        List<PayEmployee> eligible = group == null ? employeeRepo.findActiveUngrouped(payClientId)
                : employeeRepo.findActiveByGroup(payClientId, group.getId());
        if (eligible.isEmpty()) {
            throw new HandyFlowException(
                    "This client has no active employees — add at least one before creating a pay run",
                    HttpStatus.BAD_REQUEST, "NO_EMPLOYEES");
        }

        PayRun run = group == null
                ? PayRun.create(tenantId.getValue(), payClientId, number, req.periodStart(), req.periodEnd(), req.payDate(), taxYear)
                : PayRun.createForGroup(tenantId.getValue(), payClientId, group.getId(), number,
                        req.periodStart(), req.periodEnd(), req.payDate(), taxYear);
        payRunRepo.save(run);
        log.info("Payroll bureau pay run created tenant={} client={} run={}",
                tenantId.getValue(), payClientId, number);
        return toPayRunResponse(run);
    }

    @Transactional
    public PayRunResponse processPayRun(TenantId tenantId, UUID payRunId) {
        PayRun run = payRunRepo.findByTenantAndId(tenantId.getValue(), payRunId)
                .orElseThrow(() -> new ResourceNotFoundException("PayRun", payRunId.toString()));
        if (!"DRAFT".equals(run.getStatus())) {
            throw new HandyFlowException("Only DRAFT pay runs can be processed",
                    HttpStatus.BAD_REQUEST, "INVALID_STATUS");
        }

        // Checks that must pass before anyone is paid: no employees, zero pay, an overlapping run (paid twice).
        List<RunReviewRules.Finding> preflight = preflightFindings(tenantId, run);
        if (RunReviewRules.blocked(preflight)) {
            String why = preflight.stream().filter(f -> RunReviewRules.BLOCK.equals(f.severity()))
                    .map(RunReviewRules.Finding::message).collect(java.util.stream.Collectors.joining(" "));
            throw new HandyFlowException("This pay run cannot be calculated yet. " + why, HttpStatus.UNPROCESSABLE_ENTITY, "RUN_CHECKS_FAILED");
        }

        // Fail closed: no approved statutory rules for the year means no run, never a zero-PAYE payslip
        // (audit 2026-11-26, D9). The same approved rules HR uses.
        za.co.handyflow.platform.shared.StatutoryYearRules rules = engine.requireRules(run.getTaxYear());

        // Weekly and fortnightly groups are taxed by the periodic method (slice 1d): the employee's amounts are per pay period.
        int periodsPerYear = 12;
        if (run.getPayGroupId() != null) {
            PayGroup group = groupService.load(tenantId, run.getPayGroupId());
            periodsPerYear = za.co.handyflow.platform.payrollbureau.domain.rules.PayPeriodRules.periodsPerYear(group.getFrequency());
        }
        List<PayEmployee> employees = run.getPayGroupId() == null
                ? employeeRepo.findActiveUngrouped(run.getPayClientId())
                : employeeRepo.findActiveByGroup(run.getPayClientId(), run.getPayGroupId());
        // The SDL threshold looks at the whole client's year, across all its pay groups.
        java.util.Map<UUID, Integer> periodsByGroup = new java.util.HashMap<>();
        // Pay components (slice 1e): recurring taxable extras count towards the payroll size; one-off items do not.
        java.util.Map<UUID, List<PayComponentService.PayLine>> componentLines = componentService.linesForRun(tenantId, run);
        java.util.Map<UUID, java.math.BigDecimal> recurringTaxable = new java.util.HashMap<>();
        for (var entry : componentLines.entrySet()) {
            for (var line : entry.getValue()) {
                if ("RECURRING".equals(line.source()) && PayComponentRules.TAXABLE_EARNING.equals(line.component().getRole())) {
                    recurringTaxable.merge(entry.getKey(), line.amount(), java.math.BigDecimal::add);
                }
            }
        }
        java.math.BigDecimal annualPayroll = engine.annualPayroll(employeeRepo.findAllActiveByClient(run.getPayClientId()),
                gid -> periodsByGroup.computeIfAbsent(gid, id -> za.co.handyflow.platform.payrollbureau.domain.rules.PayPeriodRules
                        .periodsPerYear(groupService.load(tenantId, id).getFrequency())), recurringTaxable);
        java.time.LocalDate monthStart = run.getPayDate().withDayOfMonth(1);
        boolean averaging = clientRepo.findActiveById(tenantId.getValue(), run.getPayClientId())
                .map(c -> PayeAveragingRules.AVERAGING.equals(c.getPayeMethod())).orElse(false);

        java.math.BigDecimal runGross = java.math.BigDecimal.ZERO, runPaye = java.math.BigDecimal.ZERO,
                runUif = java.math.BigDecimal.ZERO, runSdl = java.math.BigDecimal.ZERO, runNet = java.math.BigDecimal.ZERO;

        for (PayEmployee emp : employees) {
            java.math.BigDecimal uifEarlier = periodsPerYear == 12 ? java.math.BigDecimal.ZERO
                    : payslipRepo.sumUifBaseInMonth(tenantId.getValue(), emp.getId(), run.getId(), monthStart, run.getPayDate());
            List<PayComponentService.PayLine> lines = componentLines.getOrDefault(emp.getId(), List.of());
            PayComponentRules.Totals extras = PayComponentRules.summarise(lines.stream()
                    .map(l -> new PayComponentRules.Line(l.component().getRole(), l.amount())).toList());
            PayrollBureauEngine.Prior prior = null;
            if (averaging) {
                long missing = payslipRepo.countWithoutRegular(tenantId.getValue(), emp.getId(), run.getTaxYear(), run.getId(), run.getPayDate());
                if (missing > 0) {
                    // Payslips from before averaging existed carry no year-to-date figures; averaging on a partial year would under-tax.
                    log.warn("PAYE averaging skipped for employee={} run={}: {} earlier payslips this tax year have no year-to-date figures", emp.getId(), run.getPayRunNumber(), missing);
                } else {
                    prior = new PayrollBureauEngine.Prior(
                            payslipRepo.sumRegularTaxable(tenantId.getValue(), emp.getId(), run.getTaxYear(), run.getId(), run.getPayDate()),
                            payslipRepo.sumRegularPaye(tenantId.getValue(), emp.getId(), run.getTaxYear(), run.getId(), run.getPayDate()),
                            PayeAveragingRules.periodsElapsed(rules.effectiveFrom(), emp.getStartDate(), run.getPayDate(), periodsPerYear));
                }
            }
            PayrollBureauEngine.Calc calc = engine.calculate(emp, rules, annualPayroll, periodsPerYear, uifEarlier, extras, prior);
            PayrollBureauEngine.PayrollResult result = calc.result();

            Payslip slip = Payslip.create(tenantId.getValue(), run.getId(), emp.getId(),
                    result.monthlySalary(), result.travelAllowance(), result.payeAmount(),
                    result.uifEmployee(), result.uifEmployer(), result.sdlAmount(),
                    result.medicalAid(), result.pension(), result.taxableIncome(), result.taxYear());
            engine.freeze(slip, emp, rules, annualPayroll, periodsPerYear, uifEarlier, extras);
            slip.recordRegular(calc.regularTaxable(), calc.regularPaye(), calc.periodicPaye());
            payslipRepo.save(slip);
            for (PayComponentService.PayLine l : lines) {
                payslipLineRepo.save(PayslipLine.of(tenantId.getValue(), slip.getId(), l.component(), l.source(), l.amount(), l.note()));
            }

            runGross = runGross.add(slip.getTotalEarnings());
            runPaye = runPaye.add(result.payeAmount());
            runUif = runUif.add(result.uifEmployee()).add(result.uifEmployer());
            runSdl = runSdl.add(result.sdlAmount());
            runNet = runNet.add(slip.getNetPay());
        }

        run.complete(runGross, runPaye, runUif, runSdl, runNet, employees.size(), TenantContext.getCurrentUserId());
        payRunRepo.save(run);

        log.info("Processed payroll bureau pay run={} employees={} gross={} paye={} net={}",
                run.getPayRunNumber(), employees.size(), runGross, runPaye, runNet);
        return toPayRunResponse(run);
    }

    // ── run checks (phase 2) ───────────────────────────────────────────────────

    private List<PayEmployee> employeesOfRun(PayRun run) {
        return run.getPayGroupId() == null
                ? employeeRepo.findActiveUngrouped(run.getPayClientId())
                : employeeRepo.findActiveByGroup(run.getPayClientId(), run.getPayGroupId());
    }

    private boolean sameGroup(PayRun a, PayRun b) {
        return java.util.Objects.equals(a.getPayGroupId(), b.getPayGroupId());
    }

    private List<RunReviewRules.Finding> preflightFindings(TenantId tenantId, PayRun run) {
        List<RunReviewRules.Facts> facts = employeesOfRun(run).stream()
                .map(e -> new RunReviewRules.Facts(e.getId(), e.getFullName(), e.getGrossSalary(), e.getIdNumber(),
                        e.getTaxNumber(), e.getBankAccountNumber(), e.getEmail()))
                .toList();
        List<String> overlapping = payRunRepo.findOverlapping(tenantId.getValue(), run.getPayClientId(), run.getId(),
                        run.getPeriodStart(), run.getPeriodEnd()).stream()
                .filter(o -> sameGroup(o, run)).map(PayRun::getPayRunNumber).toList();
        return RunReviewRules.preflight(facts, overlapping);
    }

    /** Before calculating: what must be fixed and what to look at. After: how the run compares with the previous one. */
    @Transactional(readOnly = true)
    public PayRunReviewResponse reviewPayRun(TenantId tenantId, UUID payRunId) {
        PayRun run = loadRun(tenantId, payRunId);
        List<RunReviewRules.Finding> findings;
        String previousNumber = null;
        if (RunLifecycleRules.DRAFT.equals(run.getStatus())) {
            findings = preflightFindings(tenantId, run);
        } else {
            PayRun previous = payRunRepo.findEarlierWithPayslips(tenantId.getValue(), run.getPayClientId(), run.getPeriodStart()).stream()
                    .filter(p -> sameGroup(p, run)).findFirst().orElse(null);
            if (previous == null || RunLifecycleRules.REVERSED.equals(run.getStatus())) {
                findings = List.of();
            } else {
                previousNumber = previous.getPayRunNumber();
                findings = RunReviewRules.variance(paysOf(tenantId, previous), paysOf(tenantId, run));
            }
        }
        List<PayRunReviewResponse.Item> items = findings.stream()
                .map(f -> new PayRunReviewResponse.Item(f.severity(), f.code(), f.employeeId(), f.employeeName(), f.message())).toList();
        long blocking = findings.stream().filter(f -> RunReviewRules.BLOCK.equals(f.severity())).count();
        return new PayRunReviewResponse(run.getId(), run.getStatus(), previousNumber, (int) blocking, findings.size() - (int) blocking, items);
    }

    private java.util.Map<UUID, RunReviewRules.Pay> paysOf(TenantId tenantId, PayRun run) {
        java.util.Map<UUID, RunReviewRules.Pay> out = new java.util.HashMap<>();
        for (Payslip p : payslipRepo.findByPayRun(tenantId.getValue(), run.getId())) {
            PayEmployee e = employeeRepo.findById(p.getPayEmployeeId()).orElse(null);
            out.put(p.getPayEmployeeId(), new RunReviewRules.Pay(e == null ? "Unknown" : e.getFullName(), p.getNetPay()));
        }
        return out;
    }

    // ── run lifecycle (phase 2) ────────────────────────────────────────────────

    private PayRun loadRun(TenantId tenantId, UUID payRunId) {
        return payRunRepo.findByTenantAndId(tenantId.getValue(), payRunId)
                .orElseThrow(() -> new ResourceNotFoundException("PayRun", payRunId.toString()));
    }

    private void requireTransition(PayRun run, String to) {
        String problem = RunLifecycleRules.transitionProblem(run.getStatus(), to);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID_STATUS");
    }

    /** Back to a draft so items can change. Only possible before the run is final, so nothing has been sent. */
    @Transactional
    public PayRunResponse reopenPayRun(TenantId tenantId, UUID payRunId) {
        PayRun run = loadRun(tenantId, payRunId);
        requireTransition(run, RunLifecycleRules.DRAFT);
        payslipLineRepo.deleteByRun(tenantId.getValue(), payRunId);
        payslipRepo.deleteByRun(tenantId.getValue(), payRunId);
        run.reopen();
        payRunRepo.save(run);
        log.info("Payroll bureau pay run reopened run={} by={}", run.getPayRunNumber(), TenantContext.getCurrentUserId());
        return toPayRunResponse(run);
    }

    /** A different user from the one who calculated the run approves it. */
    @Transactional
    public PayRunResponse approvePayRun(TenantId tenantId, UUID payRunId) {
        PayRun run = loadRun(tenantId, payRunId);
        requireTransition(run, RunLifecycleRules.APPROVED);
        String problem = RunLifecycleRules.approvalProblem(run.getCalculatedBy(), TenantContext.getCurrentUserId());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.FORBIDDEN, "SELF_APPROVAL");
        UUID reviewerId = clientRepo.findActiveById(tenantId.getValue(), run.getPayClientId()).map(PayClient::getReviewerUserId).orElse(null);
        boolean admin = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication() != null
                && org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication().getAuthorities().stream()
                        .anyMatch(a -> "PAYROLLBUREAU_ADMIN".equals(a.getAuthority()));
        String notReviewer = za.co.handyflow.platform.payrollbureau.domain.rules.ReviewerRules.approvalProblem(reviewerId, TenantContext.getCurrentUserId(), admin);
        if (notReviewer != null) throw new HandyFlowException(notReviewer, HttpStatus.FORBIDDEN, "NOT_ASSIGNED_REVIEWER");
        run.approve(TenantContext.getCurrentUserId());
        payRunRepo.save(run);
        log.info("Payroll bureau pay run approved run={} by={}", run.getPayRunNumber(), TenantContext.getCurrentUserId());
        return toPayRunResponse(run);
    }

    /** The bureau has approved the run; the client is asked to sign it off. Needs the client to have approval switched on. */
    /** Removes a run's payslips and their lines, for a run that is going back to a draft. */
    @Transactional
    public void deletePayslipsOfRun(TenantId tenantId, UUID payRunId) {
        payslipLineRepo.deleteByRun(tenantId.getValue(), payRunId);
        payslipRepo.deleteByRun(tenantId.getValue(), payRunId);
    }

    @Transactional
    public PayRunResponse sendToClient(TenantId tenantId, UUID payRunId) {
        PayRun run = loadRun(tenantId, payRunId);
        PayClient client = clientRepo.findActiveById(tenantId.getValue(), run.getPayClientId())
                .orElseThrow(() -> new ResourceNotFoundException("PayClient", run.getPayClientId().toString()));
        if (!client.isClientApprovalRequired()) {
            throw new HandyFlowException("This client does not approve its own pay runs. Switch client approval on first, or finalise the run.",
                    HttpStatus.BAD_REQUEST, "CLIENT_APPROVAL_OFF");
        }
        requireTransition(run, RunLifecycleRules.AWAITING_CLIENT);
        run.sendToClient(TenantContext.getCurrentUserId());
        payRunRepo.save(run);
        log.info("Payroll bureau pay run sent to client run={} by={}", run.getPayRunNumber(), TenantContext.getCurrentUserId());
        clientNotices.notify(client, NotificationRules.RUN_AWAITING, run.getId().toString(),
                "Pay run " + run.getPayRunNumber() + " needs your approval",
                "A pay run is waiting for your approval",
                "Pay run " + run.getPayRunNumber() + " for " + run.getPeriodStart() + " to " + run.getPeriodEnd() + " (pay day " + run.getPayDate() + ") is ready. Please check it and approve or decline it in your portal.");
        return toPayRunResponse(run);
    }

    /** How PAYE on regular pay is worked out for this client. Applies to runs processed from now on; payslips already made are not touched. */
    @Transactional
    public PayClientResponse setPayeMethod(TenantId tenantId, UUID clientId, String method) {
        if (!PayeAveragingRules.valid(method)) {
            throw new HandyFlowException("The method must be PERIODIC or AVERAGING.", HttpStatus.BAD_REQUEST, "INVALID_PAYE_METHOD");
        }
        PayClient c = clientRepo.findActiveById(tenantId.getValue(), clientId)
                .orElseThrow(() -> new ResourceNotFoundException("PayClient", clientId.toString()));
        c.setPayeMethod(method);
        clientRepo.save(c);
        log.info("Payroll bureau PAYE method client={} method={} by={}", clientId, method, TenantContext.getCurrentUserId());
        return toClientResponse(c);
    }

    @Transactional
    public PayClientResponse setClientApprovalRequired(TenantId tenantId, UUID clientId, boolean required) {
        PayClient c = clientRepo.findActiveById(tenantId.getValue(), clientId)
                .orElseThrow(() -> new ResourceNotFoundException("PayClient", clientId.toString()));
        c.setClientApprovalRequired(required);
        clientRepo.save(c);
        return toClientResponse(c);
    }

    /** Locks the run. From here its payslips can be sent and it can be billed; it can only be reversed. */
    @Transactional
    public PayRunResponse finalisePayRun(TenantId tenantId, UUID payRunId) {
        PayRun run = loadRun(tenantId, payRunId);
        requireTransition(run, RunLifecycleRules.FINALISED);
        boolean clientApproves = clientRepo.findActiveById(tenantId.getValue(), run.getPayClientId())
                .map(PayClient::isClientApprovalRequired).orElse(false);
        String needClient = RunLifecycleRules.finalisationProblem(clientApproves, run.getStatus());
        if (needClient != null) throw new HandyFlowException(needClient, HttpStatus.BAD_REQUEST, "CLIENT_APPROVAL_REQUIRED");
        run.finalise(TenantContext.getCurrentUserId());
        payRunRepo.save(run);
        log.info("Payroll bureau pay run finalised run={} by={}", run.getPayRunNumber(), TenantContext.getCurrentUserId());
        clientRepo.findActiveById(tenantId.getValue(), run.getPayClientId()).ifPresent(c ->
                clientNotices.notify(c, NotificationRules.RUN_FINALISED, run.getId().toString(),
                        "Pay run " + run.getPayRunNumber() + " is final",
                        "Your pay run is final",
                        "Pay run " + run.getPayRunNumber() + " for " + run.getPeriodStart() + " to " + run.getPeriodEnd() + " is final. You can see the figures and download payslips in your portal."));
        return toPayRunResponse(run);
    }

    /** A finalised run is never deleted or edited. Reversing keeps it and its payslips on record, marked reversed. */
    @Transactional
    public PayRunResponse reversePayRun(TenantId tenantId, UUID payRunId, String reason) {
        PayRun run = loadRun(tenantId, payRunId);
        requireTransition(run, RunLifecycleRules.REVERSED);
        String problem = RunLifecycleRules.reversalProblem(reason);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "REASON_REQUIRED");
        run.reverse(TenantContext.getCurrentUserId(), reason);
        payRunRepo.save(run);
        log.warn("Payroll bureau pay run REVERSED run={} by={} reason={}", run.getPayRunNumber(), TenantContext.getCurrentUserId(), reason);
        return toPayRunResponse(run);
    }

    @Transactional(readOnly = true)
    public List<PayslipResponse> getPayslips(TenantId tenantId, UUID payRunId) {
        // The run must belong to the caller's tenant, and the payslip query is
        // tenant-scoped as well (audit 2026-11-26, D1).
        payRunRepo.findByTenantAndId(tenantId.getValue(), payRunId)
                .orElseThrow(() -> new ResourceNotFoundException("PayRun", payRunId.toString()));
        return payslipRepo.findByPayRun(tenantId.getValue(), payRunId).stream().map(this::toPayslipResponse).toList();
    }

    /**
     * Idempotent — safe to re-run for a year already generated (checks
     * existsForPeriod before inserting each one), same pattern
     * AccountantService.generateDeadlines() already uses for the
     * accounting-side equivalent.
     */
    @Transactional
    public List<PayDeadlineResponse> generateDeadlines(TenantId tenantId, UUID payClientId, int year) {
        PayClient client = findActiveClient(tenantId, payClientId); // reuse existing helper name if different
        List<PayDeadline> generated = deadlineEngine.generateForClient(client, year);
        int created = 0;
        for (PayDeadline d : generated) {
            if (!deadlineRepo.existsForPeriod(payClientId, d.getDeadlineType(), d.getPeriodYear(), d.getPeriodMonth())) {
                deadlineRepo.save(d);
                created++;
            }
        }
        log.info("Generated {} new payroll deadlines (of {} candidates) client={} year={}",
                created, generated.size(), payClientId, year);
        return getDeadlines(tenantId, payClientId);
    }

    @Transactional(readOnly = true)
    public List<PayDeadlineResponse> getDeadlines(TenantId tenantId, UUID payClientId) {
        requireClientOwnership(tenantId, payClientId); // reuse the helper already added for employees
        LocalDate today = LocalDate.now();
        return deadlineRepo.findByClient(payClientId).stream()
                .map(d -> new PayDeadlineResponse(d.getId(), d.getDeadlineType(), d.getPeriodYear(),
                        d.getPeriodMonth(), d.getAdjustedDueDate(), d.getStatus(), d.getFiledDate(),
                        ChronoUnit.DAYS.between(today, d.getAdjustedDueDate())))
                .toList();
    }

    @Transactional
    public PayDeadlineResponse markDeadlineFiled(TenantId tenantId, UUID deadlineId) {
        PayDeadline deadline = deadlineRepo.findById(deadlineId)
                .filter(d -> d.getTenantId().equals(tenantId.getValue()))
                .orElseThrow(() -> new ResourceNotFoundException("PayDeadline", deadlineId.toString()));
        deadline.markFiled(LocalDate.now());
        deadlineRepo.save(deadline);
        return new PayDeadlineResponse(deadline.getId(), deadline.getDeadlineType(), deadline.getPeriodYear(),
                deadline.getPeriodMonth(), deadline.getAdjustedDueDate(), deadline.getStatus(),
                deadline.getFiledDate(), 0);
    }

    @Transactional
    public PayEmployeeDocumentResponse uploadDocument(TenantId tenantId, UUID payEmployeeId,
                                                      String docType, org.springframework.web.multipart.MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("A file is required");
        }
        employeeRepo.findActiveById(tenantId.getValue(), payEmployeeId)
                .orElseThrow(() -> new ResourceNotFoundException("PayEmployee", payEmployeeId.toString()));

        String storageKey;
        try {
            storageKey = fileStorageService.store(
                    "payrollbureau-employee-docs/" + tenantId.getValue(),
                    file.getOriginalFilename(), file.getContentType(), file.getBytes());
        } catch (java.io.IOException e) {
            log.error("Failed to store employee document for employee={}: {}", payEmployeeId, e.getMessage(), e);
            throw new RuntimeException("Failed to store document", e);
        }

        PayEmployeeDocument doc = PayEmployeeDocument.create(tenantId.getValue(), payEmployeeId, docType,
                file.getOriginalFilename(), file.getContentType(), storageKey, file.getSize());
        documentRepo.save(doc);
        log.info("Uploaded employee document={} type={} employee={} sizeBytes={}",
                doc.getId(), docType, payEmployeeId, file.getSize());
        return toDocumentResponse(doc);
    }

    @Transactional(readOnly = true)
    public List<PayEmployeeDocumentResponse> getDocuments(TenantId tenantId, UUID payEmployeeId) {
        employeeRepo.findActiveById(tenantId.getValue(), payEmployeeId)
                .orElseThrow(() -> new ResourceNotFoundException("PayEmployee", payEmployeeId.toString()));
        return documentRepo.findByEmployee(payEmployeeId).stream().map(this::toDocumentResponse).toList();
    }

    /** Returns raw bytes + metadata for the controller to stream — same shape as ClinicLabService.DownloadedFile. */
    @Transactional(readOnly = true)
    public DownloadedDocument downloadDocument(TenantId tenantId, UUID documentId) {
        PayEmployeeDocument doc = documentRepo.findByTenantAndId(tenantId.getValue(), documentId)
                .orElseThrow(() -> new ResourceNotFoundException("PayEmployeeDocument", documentId.toString()));
        byte[] content;
        try {
            content = fileStorageService.retrieve(doc.getStorageKey());
        } catch (java.io.IOException e) {
            log.error("Failed to retrieve employee document={}: {}", documentId, e.getMessage(), e);
            throw new RuntimeException("Failed to retrieve document", e);
        }
        return new DownloadedDocument(content, doc.getFileName(), doc.getContentType());
    }

    @Transactional
    public PayFeeNoteResponse generateFeeNote(TenantId tenantId, UUID payClientId, CreatePayFeeNoteRequest req) {
        PayClient client = findActiveClient(tenantId, payClientId);
        PayRun run = payRunRepo.findByTenantAndId(tenantId.getValue(), req.payRunId())
                .orElseThrow(() -> new ResourceNotFoundException("PayRun", req.payRunId().toString()));
        if (!RunLifecycleRules.FINALISED.equals(run.getStatus())) {
            throw new HandyFlowException("Can only bill a FINALISED pay run — this one is "
                    + run.getStatus(), HttpStatus.BAD_REQUEST, "PAYRUN_NOT_FINALISED");
        }
        if (!run.getPayClientId().equals(payClientId)) {
            throw new ResourceNotFoundException("PayRun", req.payRunId().toString());
        }

        if (!feeNoteRepo.findActiveByRun(tenantId.getValue(), run.getId()).isEmpty()) {
            throw new HandyFlowException("This pay run has already been billed. Cancel its fee note first if it has to be billed again.",
                    HttpStatus.CONFLICT, "FEE_NOTE_EXISTS");
        }

        int employees = run.getEmployeeCount() == null ? 0 : run.getEmployeeCount();
        FeeRules.RunFee runFee = FeeRules.runFee(client.getPerEmployeeFee(), employees, client.getMinimumFeePerRun());
        // Extra fixed charges: per-run ones always, monthly and annual ones once in their period.
        List<PayClientCharge> dueCharges = new ArrayList<>();
        for (PayClientCharge c : chargeRepo.findActiveByClient(tenantId.getValue(), payClientId)) {
            boolean billed = !FeeRules.PER_RUN.equals(c.getBilling()) && feeNoteLineRepo.countChargeBilled(tenantId.getValue(), payClientId, c.getId(),
                    FeeRules.periodStart(c.getBilling(), req.invoiceDate()), FeeRules.periodEnd(c.getBilling(), req.invoiceDate())) > 0;
            if (FeeRules.chargeDue(c.getBilling(), billed)) dueCharges.add(c);
        }
        java.math.BigDecimal subtotal = runFee.amount();
        for (PayClientCharge c : dueCharges) subtotal = subtotal.add(c.getAmount());
        subtotal = subtotal.setScale(2, java.math.RoundingMode.HALF_UP);
        // Line 1 is the run, then the fixed charges in the order of the price list.
        List<InvoiceVat.Line> sold = new ArrayList<>(List.of(new InvoiceVat.Line(InvoiceVat.Supply.PAYROLL, runFee.amount())));
        for (PayClientCharge c : dueCharges) sold.add(new InvoiceVat.Line(InvoiceVat.Supply.PAYROLL, c.getAmount()));
        InvoiceVat.Result tax = vat.on(tenantId, req.invoiceDate(), InvoiceVat.Before.ticked(req.includeVat()), req.lowerVat(), sold);

        // One series for the whole bureau (V1550). Each client had its own before, so two clients both got PFN00001 from the same seller.
        String invoiceNumber = numbering.next(tenantId, "PAYROLLBUREAU_FEENOTE", "PFN");
        PayFeeNote feeNote = PayFeeNote.create(tenantId.getValue(), payClientId, invoiceNumber,
                req.invoiceDate(), req.dueDate(), subtotal, tax.vat());
        feeNote.recordVat(tax);
        feeNote.linkToRun(run.getId());
        try {
            feeNoteRepo.saveAndFlush(feeNote);
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            if (String.valueOf(e.getMessage()).contains("uq_pay_fee_notes_tenant_number"))
                throw new HandyFlowException("Fee note number " + invoiceNumber + " is already used. Try again.", HttpStatus.CONFLICT, "NUMBER_TAKEN");
            throw new HandyFlowException("This pay run has just been billed by someone else.", HttpStatus.CONFLICT, "FEE_NOTE_EXISTS");
        }

        feeNoteLineRepo.save((runFee.minimumApplied()
                ? PayFeeNoteLine.minimumFee(feeNote.getId(), run.getPayRunNumber(), employees, runFee.amount())
                : PayFeeNoteLine.forPayRun(feeNote.getId(), run.getPayRunNumber(), employees, client.getPerEmployeeFee())).vat(tax.lines().get(0)));
        for (int i = 0; i < dueCharges.size(); i++) feeNoteLineRepo.save(PayFeeNoteLine.forCharge(feeNote.getId(), dueCharges.get(i)).vat(tax.lines().get(i + 1)));

        // FIX: backlog 1.6 — was previously nothing here; a whole fee
        // note's worth of revenue never reached the general ledger.
        postFeeNoteRevenueJournal(tenantId, feeNote, subtotal, tax.vat());

        log.info("Generated payroll bureau fee note={} client={} payRun={} amount={}",
                invoiceNumber, payClientId, run.getPayRunNumber(), feeNote.getTotal());
        return toFeeNoteResponse(feeNote);
    }

    /** Cancels a fee note that has no payments and reverses its ledger entry. Its pay run can then be billed again. */
    @Transactional
    public PayFeeNoteResponse cancelFeeNote(TenantId tenantId, UUID feeNoteId, String reason) {
        PayFeeNote feeNote = feeNoteRepo.findByTenantAndId(tenantId.getValue(), feeNoteId)
                .orElseThrow(() -> new ResourceNotFoundException("PayFeeNote", feeNoteId.toString()));
        String problem = FeeRules.cancelProblem(feeNote.getStatus(), feeNote.getAmountPaid(), reason);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "CANNOT_CANCEL");
        feeNote.cancel(TenantContext.getCurrentUserId(), reason);
        feeNoteRepo.save(feeNote);
        postFeeNoteReversalJournal(tenantId, feeNote);
        log.warn("Payroll bureau fee note CANCELLED note={} by={} reason={}", feeNote.getInvoiceNumber(), TenantContext.getCurrentUserId(), reason);
        return toFeeNoteResponse(feeNote);
    }

    private void postFeeNoteReversalJournal(TenantId tenantId, PayFeeNote feeNote) {
        if (seams != null && seams.skip(tenantId, "accounting", "payrollbureau:fee-note-reversal")) return;
        try {
            UUID arAccountId = findAccountByCode(tenantId, AR_ACCOUNT_CODE);
            UUID revenueAccountId = findAccountByCode(tenantId, REVENUE_ACCOUNT_CODE);
            boolean hasVat = feeNote.getVatAmount() != null && feeNote.getVatAmount().compareTo(BigDecimal.ZERO) > 0;
            UUID vatAccountId = hasVat ? findAccountByCode(tenantId, VAT_ACCOUNT_CODE) : null;
            if (arAccountId == null || revenueAccountId == null || (hasVat && vatAccountId == null)) {
                accountingFacade.recordPostingFailure(tenantId, PostingKeys.of("payrollbureau", "fee-note-cancelled", feeNote.getId()), "Payroll bureau fee note cancelled: " + feeNote.getInvoiceNumber(),
                        "The chart of accounts has no active account " + (arAccountId == null ? AR_ACCOUNT_CODE : revenueAccountId == null ? REVENUE_ACCOUNT_CODE : VAT_ACCOUNT_CODE));
                return;
            }
            List<CreateJournalEntryRequest.JournalLineRequest> lines = new ArrayList<>();
            lines.add(new CreateJournalEntryRequest.JournalLineRequest(arAccountId, "Cancelled — " + feeNote.getInvoiceNumber(), null, feeNote.getTotal()));
            lines.add(new CreateJournalEntryRequest.JournalLineRequest(revenueAccountId, "Bureau fee reversed — " + feeNote.getInvoiceNumber(), feeNote.getSubtotal(), null));
            if (hasVat) {
                lines.add(new CreateJournalEntryRequest.JournalLineRequest(vatAccountId, "VAT output reversed — " + feeNote.getInvoiceNumber(), feeNote.getVatAmount(), null));
            }
            CreateJournalEntryRequest req = new CreateJournalEntryRequest(LocalDate.now(),
                    "Payroll bureau fee note cancelled: " + feeNote.getInvoiceNumber(), feeNote.getInvoiceNumber(), "MANUAL", lines);
            accountingFacade.postOnceOrRecord(tenantId, PostingKeys.of("payrollbureau", "fee-note-cancelled", feeNote.getId()), req);
        } catch (Exception e) {
            accountingFacade.recordUnexpectedPostingFailure(tenantId, PostingKeys.of("payrollbureau", "fee-note-cancelled", feeNote.getId()), "Payroll bureau fee note cancelled: " + feeNote.getInvoiceNumber(), e);
            log.error("Failed to post the reversal for feeNote={} tenant={}: {}", feeNote.getId(), tenantId, e.getMessage(), e);
        }
    }

    /**
     * FIX: backlog 1.6. See generateFeeNote()'s own call-site comment.
     */
    private void postFeeNoteRevenueJournal(TenantId tenantId, PayFeeNote feeNote,
                                           BigDecimal subtotal, BigDecimal vatAmount) {
        if (seams != null && seams.skip(tenantId, "accounting", "payrollbureau:fee-note")) return;
        try {
            UUID arAccountId = findAccountByCode(tenantId, AR_ACCOUNT_CODE);
            UUID revenueAccountId = findAccountByCode(tenantId, REVENUE_ACCOUNT_CODE);
            if (arAccountId == null || revenueAccountId == null) {
                accountingFacade.recordPostingFailure(tenantId, PostingKeys.of("payrollbureau", "fee-note-issued", feeNote.getId()), "Payroll bureau fee note: " + feeNote.getInvoiceNumber(),
                        "The chart of accounts has no active account " + (arAccountId == null ? AR_ACCOUNT_CODE : REVENUE_ACCOUNT_CODE));
                return;
            }
            boolean hasVat = vatAmount != null && vatAmount.compareTo(BigDecimal.ZERO) > 0;
            UUID vatAccountId = null;
            if (hasVat) {
                vatAccountId = findAccountByCode(tenantId, VAT_ACCOUNT_CODE);
                if (vatAccountId == null) {
                    accountingFacade.recordPostingFailure(tenantId, PostingKeys.of("payrollbureau", "fee-note-issued", feeNote.getId()), "Payroll bureau fee note: " + feeNote.getInvoiceNumber(),
                            "The chart of accounts has no active account " + VAT_ACCOUNT_CODE);
                    return;
                }
            }

            List<CreateJournalEntryRequest.JournalLineRequest> lines = new ArrayList<>();
            lines.add(new CreateJournalEntryRequest.JournalLineRequest(
                    arAccountId, "Payroll bureau fee — " + feeNote.getInvoiceNumber(), feeNote.getTotal(), null));
            lines.add(new CreateJournalEntryRequest.JournalLineRequest(
                    revenueAccountId, "Bureau fee revenue — " + feeNote.getInvoiceNumber(), null, subtotal));
            if (hasVat) {
                lines.add(new CreateJournalEntryRequest.JournalLineRequest(
                        vatAccountId, "VAT output — " + feeNote.getInvoiceNumber(), null, vatAmount));
            }

            CreateJournalEntryRequest req = new CreateJournalEntryRequest(
                    LocalDate.now(), "Payroll bureau fee note: " + feeNote.getInvoiceNumber(),
                    feeNote.getInvoiceNumber(), "MANUAL", lines);

            // Finance patch F3/F4: posted once per business event, in its own transaction; a failure is queued in Accounting.
            JournalEntryResponse created = accountingFacade.postOnceOrRecord(tenantId, PostingKeys.of("payrollbureau", "fee-note-issued", feeNote.getId()), req);
            log.info("Posted revenue journal for fee note={} tenant={}", feeNote.getInvoiceNumber(), tenantId);
        } catch (Exception e) {
            accountingFacade.recordUnexpectedPostingFailure(tenantId, PostingKeys.of("payrollbureau", "fee-note-issued", feeNote.getId()), "Payroll bureau fee note: " + feeNote.getInvoiceNumber(), e);
            log.error("Failed to post revenue journal for feeNote={} tenant={}: {}",
                    feeNote.getId(), tenantId, e.getMessage(), e);
        }
    }

    @Transactional
    public PayFeeNoteResponse sendFeeNote(TenantId tenantId, UUID feeNoteId) {
        PayFeeNote feeNote = feeNoteRepo.findByTenantAndId(tenantId.getValue(), feeNoteId)
                .orElseThrow(() -> new ResourceNotFoundException("PayFeeNote", feeNoteId.toString()));
        PayClient client = clientRepo.findActiveById(tenantId.getValue(), feeNote.getPayClientId())
                .orElseThrow(() -> new ResourceNotFoundException("PayClient", feeNote.getPayClientId().toString()));

        if (client.getContactEmail() == null || client.getContactEmail().isBlank()) {
            throw new HandyFlowException(
                    "This client has no contact email on file — add one before sending invoices",
                    HttpStatus.BAD_REQUEST, "MISSING_CONTACT_EMAIL");
        }

        feeNote.markSent();
        feeNoteRepo.save(feeNote);

        emailService.send(client.getContactEmail(),
                "Invoice " + feeNote.getInvoiceNumber(),
                za.co.handyflow.platform.shared.EmailTemplates.feeNote(
                        client.getTradingName(), feeNote.getInvoiceNumber(),
                        feeNote.getTotal().toPlainString(), feeNote.getDueDate().toString()));
        return toFeeNoteResponse(feeNote);
    }

    @Transactional
    public PayFeeNoteResponse recordPayment(TenantId tenantId, UUID feeNoteId,
                                            RecordPayFeeNotePaymentRequest req, UUID userId, String userName) {
        PayFeeNote feeNote = feeNoteRepo.findByTenantAndId(tenantId.getValue(), feeNoteId)
                .orElseThrow(() -> new ResourceNotFoundException("PayFeeNote", feeNoteId.toString()));

        String key = req.idempotencyKey() == null || req.idempotencyKey().isBlank() ? null : req.idempotencyKey().trim();
        var before = key == null ? Optional.<PayPayment>empty() : paymentRepo.findByRequestKey(tenantId.getValue(), key);
        if (before.isPresent()) {
            if (before.get().getFeeNoteId().equals(feeNoteId) && before.get().getAmount().compareTo(req.amount()) == 0) return toFeeNoteResponse(feeNote);
            throw new HandyFlowException("This request was already used for another payment. Close the payment window and open it again.", HttpStatus.CONFLICT, "IDEMPOTENCY_KEY_REUSED");
        }

        PayPayment payment = PayPayment.create(tenantId.getValue(), feeNoteId, req.amount(),
                req.paidDate(), req.method(), req.reference(), userId, userName, key);
        paymentRepo.save(payment);

        feeNote.recordPayment(req.amount());
        feeNoteRepo.save(feeNote);

        // Written first: the journal is made in a transaction of its own, and must not stay behind when this payment turns out to be a repeat.
        paymentRepo.flush();
        postPaymentJournal(tenantId, feeNote, payment, req.bankAccountId());

        log.info("Recorded payment={} against payroll bureau fee note={} newStatus={}",
                req.amount(), feeNote.getInvoiceNumber(), feeNote.getStatus());
        return toFeeNoteResponse(feeNote);
    }

    /** Debit the bank that received it, credit debtors, once for this payment. The bank is never guessed: without one the payment goes to Accounting's posting problems. */
    private void postPaymentJournal(TenantId tenantId, PayFeeNote feeNote, PayPayment payment, UUID bankAccountId) {
        if (seams != null && seams.skip(tenantId, "accounting", "payrollbureau:payment")) return;
        BigDecimal amount = payment.getAmount();
        String key = PostingKeys.of("payrollbureau", "payment-received", payment.getId()), what = "Payment received: " + feeNote.getInvoiceNumber();
        try {
            if (bankAccountId == null) {
                accountingFacade.recordPostingFailure(tenantId, key, what, "The payment has no bank account");
                return;
            }
            Optional<UUID> bankGl = accountingFacade.resolveBankAccountGL(tenantId, bankAccountId);
            if (bankGl.isEmpty()) {
                accountingFacade.recordPostingFailure(tenantId, key, what, "The bank account is closed or not linked to a ledger account");
                return;
            }
            UUID arAccountId = findAccountByCode(tenantId, AR_ACCOUNT_CODE);
            if (arAccountId == null) {
                accountingFacade.recordPostingFailure(tenantId, key, what, "The chart of accounts has no active account " + AR_ACCOUNT_CODE);
                return;
            }

            List<CreateJournalEntryRequest.JournalLineRequest> lines = List.of(
                    new CreateJournalEntryRequest.JournalLineRequest(
                            bankGl.get(), "Payment received — " + feeNote.getInvoiceNumber(), amount, null),
                    new CreateJournalEntryRequest.JournalLineRequest(
                            arAccountId, "Payment received — " + feeNote.getInvoiceNumber(), null, amount));

            CreateJournalEntryRequest req = new CreateJournalEntryRequest(
                    payment.getPaidDate(), what,
                    feeNote.getInvoiceNumber(), "PAYMENT", lines);

            // Finance patch F4: own transaction, failures queued in Accounting. The key is the payment itself.
            accountingFacade.postOnceOrRecord(tenantId, key, req);
            log.info("Posted payment journal for feeNote={} tenant={}", feeNote.getInvoiceNumber(), tenantId);
        } catch (Exception e) {
            accountingFacade.recordUnexpectedPostingFailure(tenantId, key, what, e);
            log.error("Failed to post payment journal for feeNote={} tenant={}: {}",
                    feeNote.getId(), tenantId, e.getMessage(), e);
        }
    }

    @Transactional(readOnly = true)
    public Page<PayFeeNoteResponse> getFeeNotes(TenantId tenantId, UUID payClientId, Pageable pageable) {
        requireClientOwnership(tenantId, payClientId);
        return feeNoteRepo.findByClient(payClientId, pageable).map(this::toFeeNoteResponse);
    }

    public record DownloadedDocument(byte[] content, String fileName, String contentType) {}

    @Transactional
    public PortalAccessGrantResponse invitePortalUser(TenantId tenantId, UUID payClientId,
                                                      String email, UUID invitedBy) {
        PayClient client = findActiveClient(tenantId, payClientId);

        boolean alreadyGranted = portalGrantRepo.findByTenantAndClient(tenantId.getValue(), payClientId).stream()
                .anyMatch(g -> g.getInviteEmail().equalsIgnoreCase(email) && !"REVOKED".equals(g.getStatus()));
        if (alreadyGranted) {
            throw new HandyFlowException(
                    "This email already has a pending or active invite for this client",
                    HttpStatus.CONFLICT, "ALREADY_INVITED");
        }

        PayPortalAccessGrant grant = PayPortalAccessGrant.createInvite(tenantId.getValue(), payClientId, email, invitedBy);
        portalGrantRepo.save(grant);

        emailService.send(email, client.getTradingName() + " has invited you to their payroll portal",
                za.co.handyflow.platform.shared.EmailTemplates.portalInvite(
                        client.getTradingName(),
                        "Payroll Bureau",
                        frontendUrl + "/payroll-bureau/portal/auth/accept-invite?token=" + grant.getInviteToken()
                ));

        log.info("Payroll bureau portal invite sent: {} -> client={}", email, payClientId);
        return toGrantResponse(grant);
    }

    @Transactional(readOnly = true)
    public List<PortalAccessGrantResponse> getPortalAccessGrants(TenantId tenantId, UUID payClientId) {
        requireClientOwnership(tenantId, payClientId);
        return portalGrantRepo.findByTenantAndClient(tenantId.getValue(), payClientId).stream()
                .map(this::toGrantResponse).toList();
    }

    @Transactional
    public PortalAccessGrantResponse revokePortalAccess(TenantId tenantId, UUID payClientId,
                                                        UUID grantId, UUID revokedBy) {
        PayPortalAccessGrant grant = portalGrantRepo.findByTenantIdAndId(tenantId.getValue(), grantId)
                .orElseThrow(() -> new ResourceNotFoundException("PortalAccessGrant", grantId.toString()));
        if (!grant.getPayClientId().equals(payClientId)) {
            throw new ResourceNotFoundException("PortalAccessGrant", grantId.toString());
        }
        grant.revoke(revokedBy);
        portalGrantRepo.save(grant);
        return toGrantResponse(grant);
    }

    @Transactional
    public PayEmployeeResponse updateEmployee(TenantId tenantId, UUID payClientId, UUID employeeId,
                                              UpdatePayEmployeeRequest req) {
        requireClientOwnership(tenantId, payClientId);
        PayEmployee emp = employeeRepo.findActiveById(tenantId.getValue(), employeeId)
                .orElseThrow(() -> new ResourceNotFoundException("PayEmployee", employeeId.toString()));
        if (!emp.getPayClientId().equals(payClientId)) {
            throw new ResourceNotFoundException("PayEmployee", employeeId.toString());
        }
        emp.setIdNumber(req.idNumber());
        emp.setTaxNumber(req.taxNumber());
        emp.setDateOfBirth(req.dateOfBirth());
        emp.setEmail(req.email());
        emp.setPhone(req.phone());
        // Pay and bank-detail changes are held until a different user approves
        // them (audit 2026-11-26, D4). The other fields above apply at once.
        BigDecimal travel = req.travelAllowance() != null ? req.travelAllowance() : BigDecimal.ZERO;
        BigDecimal pension = req.pensionContribution() != null ? req.pensionContribution() : BigDecimal.ZERO;
        BigDecimal medical = req.medicalAidContribution() != null ? req.medicalAidContribution() : BigDecimal.ZERO;
        boolean held = changeService.touchesControlledFields(emp, req.grossSalary(), travel, pension, medical,
                req.bankName(), req.bankAccountNumber(), req.bankBranchCode());
        if (held) {
            changeService.submit(emp, TenantContext.getCurrentUserId(), req.grossSalary(), travel, pension, medical,
                    req.bankName(), req.bankAccountNumber(), req.bankBranchCode());
        }
        employeeRepo.save(emp);
        log.info("Updated payroll bureau employee={} tenant={} changeHeld={}", employeeId, tenantId.getValue(), held);
        return toEmployeeResponse(emp, held);
    }

    @Transactional(readOnly = true)
    public PayslipCalculationResponse getPayslipCalculation(TenantId tenantId, UUID payRunId, UUID payslipId) {
        payRunRepo.findByTenantAndId(tenantId.getValue(), payRunId)
                .orElseThrow(() -> new ResourceNotFoundException("PayRun", payRunId.toString()));
        Payslip p = payslipRepo.findByPayRun(tenantId.getValue(), payRunId).stream()
                .filter(x -> x.getId().equals(payslipId)).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Payslip", payslipId.toString()));
        return new PayslipCalculationResponse(p.getId(), p.getTaxYear(), p.getRulesFingerprint() != null,
                p.getRulesEffectiveFrom(), p.getRulesEffectiveTo(), p.getRulesFingerprint(), p.getFormulaVersion(),
                p.getGrossSalary(), p.getTravelAllowance(), p.getPension(), p.getMedicalAid(),
                p.getInputDateOfBirth(), p.getInputMedicalMembers(), p.getInputAnnualPayroll());
    }

    @Transactional(readOnly = true)
    public List<za.co.handyflow.platform.payrollbureau.dto.PayComponentDtos.PayslipLineResponse> getPayslipLines(
            TenantId tenantId, UUID payRunId, UUID payslipId) {
        payRunRepo.findByTenantAndId(tenantId.getValue(), payRunId)
                .orElseThrow(() -> new ResourceNotFoundException("PayRun", payRunId.toString()));
        Payslip p = payslipRepo.findByPayRun(tenantId.getValue(), payRunId).stream()
                .filter(x -> x.getId().equals(payslipId)).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Payslip", payslipId.toString()));
        return payslipLineRepo.findByPayslip(tenantId.getValue(), p.getId()).stream()
                .map(l -> new za.co.handyflow.platform.payrollbureau.dto.PayComponentDtos.PayslipLineResponse(
                        l.getCode(), l.getName(), l.getRole(), l.getSarsCode(), l.getSource(), l.getAmount(), l.getNote()))
                .toList();
    }

    @Transactional(readOnly = true)
    public byte[] generatePayslipPdf(TenantId tenantId, UUID payRunId, UUID payslipId) {
        PayRun run = payRunRepo.findByTenantAndId(tenantId.getValue(), payRunId)
                .orElseThrow(() -> new ResourceNotFoundException("PayRun", payRunId.toString()));
        PayClient client = findActiveClient(tenantId, run.getPayClientId());
        Payslip payslip = payslipRepo.findById(payslipId)
                .filter(p -> p.getPayRunId().equals(payRunId))
                .orElseThrow(() -> new ResourceNotFoundException("Payslip", payslipId.toString()));
        PayEmployee emp = employeeRepo.findActiveById(tenantId.getValue(), payslip.getPayEmployeeId())
                .orElseThrow(() -> new ResourceNotFoundException("PayEmployee", payslip.getPayEmployeeId().toString()));
        return designedPayslip(tenantId, payslip, emp, run, client, tryLoadLogoBytes(tenantId, client),
                designService.designFor(tenantId.getValue(), client.getId()));
    }

    /** The payslip PDF in the client's saved design, with leave balances when the design asks for them. */
    private byte[] designedPayslip(TenantId tenantId, Payslip payslip, PayEmployee emp, PayRun run, PayClient client, byte[] logoBytes,
                                   za.co.handyflow.platform.payrollbureau.domain.rules.DesignRules.Design design) {
        List<String> leaveLines = design.leaveBalances()
                ? leaveService.existingBalancesFor(tenantId.getValue(), client.getId(), emp.getId()).stream()
                    .map(b -> b.leaveTypeName() + ": " + b.balance().stripTrailingZeros().toPlainString() + " days").toList()
                : List.of();
        return payslipPdfGenerator.generate(payslip, emp, run, client, logoBytes,
                payslipLineRepo.findByPayslip(tenantId.getValue(), payslip.getId()), design, leaveLines);
    }

    public record PayslipDeliveryResult(int sent, int skippedNoEmail, List<String> skippedEmployeeNames,
                                        int failed, List<String> failedEmployeeNames, int alreadySent,
                                        int stillRetryable) {}

    /** Sends every payslip not yet sent. Anything already SENT is skipped, so it is safe to click again. */
    @Transactional
    public PayslipDeliveryResult emailPayslips(TenantId tenantId, UUID payRunId) {
        return emailPayslips(tenantId, payRunId, false, false);
    }

    /**
     * @param resendAll  send again even to payslips already SENT (a person asked for it)
     * @param automatic  true from the daily job, which stops retrying a payslip after
     *                   {@link DeliveryRules#MAX_AUTO_ATTEMPTS} failed attempts
     */
    @Transactional
    public PayslipDeliveryResult emailPayslips(TenantId tenantId, UUID payRunId, boolean resendAll, boolean automatic) {
        PayRun run = payRunRepo.findByTenantAndId(tenantId.getValue(), payRunId)
                .orElseThrow(() -> new ResourceNotFoundException("PayRun", payRunId.toString()));
        if (!RunLifecycleRules.payslipsCanBeSent(run.getStatus())) {
            throw new HandyFlowException("Payslips are sent once the pay run is finalised. This one is " + run.getStatus() + ".",
                    HttpStatus.BAD_REQUEST, "PAYRUN_NOT_FINALISED");
        }
        PayClient client = findActiveClient(tenantId, run.getPayClientId());
        byte[] logoBytes = tryLoadLogoBytes(tenantId, client);
        var design = designService.designFor(tenantId.getValue(), client.getId());
        List<Payslip> payslips = payslipRepo.findByPayRun(tenantId.getValue(), payRunId);
        java.util.Map<UUID, PayslipDelivery> records = new java.util.HashMap<>();
        for (PayslipDelivery d : deliveryRepo.findByRun(tenantId.getValue(), payRunId)) records.put(d.getPayslipId(), d);

        int sent = 0, alreadySent = 0, stillRetryable = 0;
        List<String> skipped = new ArrayList<>();
        List<String> failedNames = new ArrayList<>();
        for (Payslip p : payslips) {
            PayslipDelivery rec = records.get(p.getId());
            if (!DeliveryRules.shouldSend(rec == null ? null : rec.getStatus(), rec == null ? 0 : rec.getAttempts(),
                    resendAll, automatic)) {
                if (rec != null && "SENT".equals(rec.getStatus())) alreadySent++;
                else if (rec != null && "FAILED".equals(rec.getStatus())) failedNames.add(nameOf(tenantId, p));
                continue;
            }
            if (rec == null) rec = PayslipDelivery.forPayslip(tenantId.getValue(), p);
            PayEmployee emp = employeeRepo.findActiveById(tenantId.getValue(), p.getPayEmployeeId()).orElse(null);
            if (emp == null || emp.getEmail() == null || emp.getEmail().isBlank()) {
                skipped.add(emp != null ? emp.getFirstName() + " " + emp.getLastName() : "Unknown");
                rec.noEmail();
                deliveryRepo.save(rec);
                continue;
            }
            try {
                byte[] pdf = designedPayslip(tenantId, p, emp, run, client, logoBytes, design);
                String subject = "Payslip — " + run.getPayRunNumber();
                String body = "Dear " + emp.getFirstName() + ",\n\nPlease find your payslip for "
                        + run.getPeriodStart() + " to " + run.getPeriodEnd() + " attached.\n\n"
                        + "Net pay: R " + p.getNetPay().setScale(2, java.math.RoundingMode.HALF_UP);
                emailService.sendWithAttachment(emp.getEmail(), subject, body, "payslip.pdf", pdf);
                rec.sent(emp.getEmail());
                sent++;
            } catch (Exception e) {
                rec.failed(emp.getEmail(), e.getMessage());
                failedNames.add(emp.getFirstName() + " " + emp.getLastName());
                if (rec.getAttempts() < DeliveryRules.MAX_AUTO_ATTEMPTS) stillRetryable++;
                log.warn("Payslip email failed run={} employee={} attempt={}: {}",
                        payRunId, emp.getId(), rec.getAttempts(), e.getMessage());
            }
            deliveryRepo.save(rec);
        }
        log.info("Payslip email delivery run={} sent={} alreadySent={} failed={} noEmail={}",
                payRunId, sent, alreadySent, failedNames.size(), skipped.size());
        return new PayslipDeliveryResult(sent, skipped.size(), skipped, failedNames.size(), failedNames,
                alreadySent, stillRetryable);
    }

    private String nameOf(TenantId tenantId, Payslip p) {
        return employeeRepo.findActiveById(tenantId.getValue(), p.getPayEmployeeId())
                .map(e -> e.getFirstName() + " " + e.getLastName()).orElse("Unknown");
    }

    // Third real EvidenceFacade consumer — same shape as Recruitment
    // Agency's CV migration: store the evidenceId (never the raw
    // storageKey), resolve through the facade, never touch
    // FileStorageService directly.

    @Transactional
    public PayClientResponse attachLogo(TenantId tenantId, UUID clientId,
                                        org.springframework.web.multipart.MultipartFile file,
                                        UUID uploadedBy, String uploadedByName) {
        PayClient client = findActiveClient(tenantId, clientId);
        za.co.handyflow.platform.evidence.dto.EvidenceResponse evidence = evidenceFacade.attach(
                tenantId, file, "LOGO", "payrollbureau", "PayClient", clientId, null, uploadedBy, uploadedByName);
        client.setLogoEvidenceId(evidence.id());
        clientRepo.save(client);
        log.info("Logo attached client={} tenant={}", clientId, tenantId.getValue());
        return toClientResponse(client);
    }

    @Transactional(readOnly = true)
    public za.co.handyflow.platform.evidence.application.EvidenceFacade.DownloadedEvidence downloadLogo(
            TenantId tenantId, UUID clientId) {
        PayClient client = findActiveClient(tenantId, clientId);
        if (client.getLogoEvidenceId() == null) {
            throw new ResourceNotFoundException("Logo", clientId.toString());
        }
        return evidenceFacade.download(tenantId, client.getLogoEvidenceId());
    }

    @Transactional
    public BureauProfileResponse attachProfileLogo(TenantId tenantId, org.springframework.web.multipart.MultipartFile file,
                                                   UUID uploadedBy, String uploadedByName) {
        PayBureauProfile profile = profileRepo.findByTenantId(tenantId.getValue())
                .orElseThrow(() -> new ResourceNotFoundException("BureauProfile", tenantId.getValue().toString()));
        za.co.handyflow.platform.evidence.dto.EvidenceResponse evidence = evidenceFacade.attach(
                tenantId, file, "LOGO", "payrollbureau", "BureauProfile", profile.getId(), null, uploadedBy, uploadedByName);
        profile.setLogoEvidenceId(evidence.id());
        profileRepo.save(profile);
        return toProfileResponse(profile);
    }

    @Transactional(readOnly = true)
    public za.co.handyflow.platform.evidence.application.EvidenceFacade.DownloadedEvidence downloadProfileLogo(TenantId tenantId) {
        PayBureauProfile profile = profileRepo.findByTenantId(tenantId.getValue())
                .orElseThrow(() -> new ResourceNotFoundException("BureauProfile", tenantId.getValue().toString()));
        if (profile.getLogoEvidenceId() == null) {
            throw new ResourceNotFoundException("Logo", tenantId.getValue().toString());
        }
        return evidenceFacade.download(tenantId, profile.getLogoEvidenceId());
    }

    // Used internally by payslip generation — logo bytes only, no
    // metadata, deliberately swallows failure. A missing/corrupt logo
    // should never block a payslip from generating; the payslip is the
    // thing that actually matters, the logo is cosmetic.
    private byte[] tryLoadLogoBytes(TenantId tenantId, PayClient client) {
        if (client.getLogoEvidenceId() == null) return null;
        try {
            return evidenceFacade.download(tenantId, client.getLogoEvidenceId()).content();
        } catch (Exception e) {
            log.warn("Failed to load logo for client={}, generating payslip without it: {}",
                    client.getId(), e.getMessage());
            return null;
        }
    }

    // ── GL helper ─────────────────────────────────────────────────────────────

    private UUID findAccountByCode(TenantId tenantId, String code) {
        return accountingFacade.getAccounts(tenantId).stream()
                .filter(a -> code.equals(a.accountCode()))
                .map(a -> a.id())
                .findFirst()
                .orElse(null);
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private PayClient findActiveClient(TenantId tenantId, UUID id) {
        return clientRepo.findActiveById(tenantId.getValue(), id)
                .orElseThrow(() -> new ResourceNotFoundException("PayClient", id.toString()));
    }

    private BureauProfileResponse toProfileResponse(PayBureauProfile p) {
        return new BureauProfileResponse(p.getId(), p.getFirmName(), p.getRegistrationNumber(),
                p.getSdlNumber(), p.getEmail(), p.getPhone(), p.getPhysicalAddress(), p.getLogoUrl());
    }

    private PayClientResponse toClientResponse(PayClient c) {
        return new PayClientResponse(c.getId(), c.getTradingName(), c.getRegistrationNumber(),
                c.getPayeReference(), c.getUifReference(), c.getSdlReference(),
                c.getPayFrequency(), c.getPayDay(), c.getContactName(), c.getContactEmail(),
                c.getContactPhone(), c.getOnboardedAt(), c.getStatus(), c.getNotes(),
                c.getAddress(), c.getLogoEvidenceId() != null, c.getCreatedAt(),
                c.isEtiClaimable(), c.getEtiClaimableNote(), c.isClientApprovalRequired(),
                c.getPerEmployeeFee(), c.getMinimumFeePerRun(),
                c.getConsultantName(), c.getReviewerName(), c.getServicePackage(), c.isOnboarding(), c.getPayeMethod());
    }

    private void requireClientOwnership(TenantId tenantId, UUID payClientId) {
        clientRepo.findActiveById(tenantId.getValue(), payClientId)
                .orElseThrow(() -> new ResourceNotFoundException("PayClient", payClientId.toString()));
    }


    //-- Mapper ------------------------------------
    private PayEmployeeResponse toEmployeeResponse(PayEmployee e, boolean changePending) {
        return new PayEmployeeResponse(e.getId(), e.getEmployeeNumber(), e.getFirstName(), e.getLastName(),
                e.getFullName(), e.getIdNumber(), e.getTaxNumber(), e.getDateOfBirth(), e.getEmail(), e.getPhone(),
                e.getGrossSalary(), e.getTravelAllowance(),
                e.getPensionContribution(), e.getMedicalAidContribution(), e.getBankName(),
                e.getBankAccountNumber(), e.getBankBranchCode(), e.getStartDate(), e.getEndDate(),
                e.getStatus(), e.getCreatedAt(), changePending, e.getPayGroupId(),
                e.getEtiIdKind(), e.isDomesticWorker(), e.isConnectedPerson(), e.isBelowMinimumWage(), e.getEtiMonthsPrior());
    }

    private PayRunResponse toPayRunResponse(PayRun r) {
        return new PayRunResponse(r.getId(), r.getPayRunNumber(), r.getPeriodStart(), r.getPeriodEnd(),
                r.getPayDate(), r.getTaxYear(), r.getStatus(), r.getTotalGross(), r.getTotalPaye(),
                r.getTotalUif(), r.getTotalSdl(), r.getTotalNet(), r.getEmployeeCount(), r.getProcessedAt(),
                r.getPayGroupId(), r.getCalculatedBy(), r.getApprovedBy(), r.getApprovedAt(), r.getFinalisedAt(),
                r.getReversedAt(), r.getReversalReason(),
                r.getSentToClientAt(), r.getClientApprovedAt(), r.getClientDeclinedAt(), r.getClientDeclineReason());
    }

    private PayslipResponse toPayslipResponse(Payslip p) {
        PayEmployee emp = employeeRepo.findById(p.getPayEmployeeId()).orElse(null);
        return new PayslipResponse(p.getId(), p.getPayEmployeeId(),
                emp != null ? emp.getFullName() : "Unknown", emp != null ? emp.getEmployeeNumber() : "—",
                p.getGrossSalary(), p.getTravelAllowance(), p.getTotalEarnings(), p.getPayeAmount(),
                p.getUifEmployee(), p.getUifEmployer(), p.getSdlAmount(), p.getMedicalAid(), p.getPension(),
                p.getTotalDeductions(), p.getNetPay(), p.getTaxableIncome(), p.getTaxYear(),
                p.getExtraEarnings(), p.getExtraDeductions());
    }

    private PayEmployeeDocumentResponse toDocumentResponse(PayEmployeeDocument d) {
        return new PayEmployeeDocumentResponse(d.getId(), d.getDocType(), d.getFileName(),
                d.getFileSizeBytes(), d.getUploadedAt());
    }

    private PayFeeNoteResponse toFeeNoteResponse(PayFeeNote f) {
        return new PayFeeNoteResponse(f.getId(), f.getInvoiceNumber(), f.getInvoiceDate(), f.getDueDate(),
                f.getSubtotal(), f.getVatAmount(), f.getTotal(), f.getAmountPaid(), f.balance(),
                f.getStatus(), f.getSentAt(), f.getPaidAt(), f.getPayRunId(), f.getCancelReason(),
                f.getVatType(), f.getVatRate(), f.getVatReason());
    }

    private PortalAccessGrantResponse toGrantResponse(PayPortalAccessGrant g) {
        return new PortalAccessGrantResponse(g.getId(), g.getInviteEmail(), g.getStatus(),
                g.getInvitedAt(), g.getAcceptedAt(), g.getRevokedAt());
    }
}