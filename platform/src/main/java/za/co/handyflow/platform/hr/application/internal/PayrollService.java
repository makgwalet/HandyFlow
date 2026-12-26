package za.co.handyflow.platform.hr.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.hr.domain.model.*;
import za.co.handyflow.platform.hr.domain.repository.*;
import za.co.handyflow.platform.hr.dto.*;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.StatutoryYearRules;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class PayrollService {

    private final HrPayRunRepository    payRunRepo;
    private final HrPayslipRepository   payslipRepo;
    private final HrEmp201Repository    emp201Repo;
    private final HrEmployeeRepository  employeeRepo;
    private final PayrollEngine         engine;
    private final PayRunNumberGenerator numberGen;
    private final StatutoryRulesService rulesService;
    private final MedicalSchemeService  medicalSchemeService;
    private final HrPayRunEventRepository eventRepo;
    private final EmployeeChangeService changeService;
    private final OvertimeService       overtimeService;
    private final za.co.handyflow.platform.shared.PublicHolidayRepository holidayRepo;
    private final HrLeaveRequestRepository leaveRepo;
    private final LeaveService          leaveService;
    private final BenefitService        benefitService;
    private final PayAdjustmentService  payAdjustmentService;
    private final Emp201Merge           emp201Merge;
    /** Optional so older constructions still work; no settings means the periodic method. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    HrPayrollSettingsRepository settingsRepo;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    EtiService etiService;
    /** Optional so older constructions still work; without it the points to check are returned once and not kept. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    PayRunWarningStore warningStore;
    /** Optional so older constructions still work; without it maternity, paternity, study and parental leave stay paid in full. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    LeavePayRuleService leavePayRules;
    /** Optional so older constructions still work; without it every employee uses the tax year's travel allowance share. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    TravelElectionService travelElections;
    /** Optional so older constructions still work; without it no agreed deductions are taken. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    DeductionService deductions;
    /** Optional so older constructions still work; without it no recurring allowances are paid. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    RecurringEarningService recurringEarnings;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    CostingService costing;
    /** Optional so older constructions still work; without it each person's history is asked for one payslip at a time, as before. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    PayrollHistoryService history;
    /** Optional so older constructions still work; without it (or with its setting off) payslips are saved one row at a time, as before. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    PayRunWriteBatching writeBatching;

    // ── Pay runs ──────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Page<PayRunResponse> getPayRuns(TenantId tenantId, Pageable pageable) {
        return payRunRepo.findAllByTenant(tenantId, pageable)
                .map(r -> toPayRunResponse(r, List.of()));
    }

    @Transactional
    public PayRunResponse createPayRun(TenantId tenantId, CreatePayRunRequest req) {
        if (req.periodEnd().isBefore(req.periodStart()))
            throw new IllegalArgumentException("The period cannot end before it starts.");
        if (req.payDate().isBefore(req.periodStart()))
            throw new IllegalArgumentException("The pay date cannot be before the period starts.");

        // The tax year is named by the year it ends, as SARS names it, and is taken from the pay date:
        // 1 March 2026 to 28 February 2027 is tax year 2027. A run is refused up front when that year has no
        // approved rules, rather than producing payslips with no tax.
        int taxYear = StatutoryYearRules.taxYearOf(req.payDate());
        rulesService.rulesFor(taxYear);

        // Two runs for one period would each pay the basic salary. Cancelled runs do not count.
        String overlap = PayRunSafetyRules.overlapProblem(costing == null
                ? payRunRepo.countOverlapping(tenantId, req.periodStart(), req.periodEnd())
                : costing.overlapping(tenantId, req.periodStart(), req.periodEnd(), req.payGroupId()));
        if (overlap != null) throw new IllegalStateException(overlap);

        String number = numberGen.next(tenantId, req.periodStart());
        HrPayRun run = HrPayRun.create(tenantId, number,
                req.periodStart(), req.periodEnd(), req.payDate(), taxYear);
        if (req.notes() != null) run.setNotes(req.notes());
        payRunRepo.save(run);
        if (costing != null) costing.limitRun(tenantId, run.getId(), req.payGroupId());
        log.info("Created pay run={} period={} to {}", number,
                req.periodStart(), req.periodEnd());
        return toPayRunResponse(run, List.of());
    }

    @Transactional
    public PayRunResponse processPayRun(TenantId tenantId, UUID payRunId, UUID actor) {
        HrPayRun run = payRunRepo.findByTenantAndId(tenantId, payRunId)
                .orElseThrow(() -> new ResourceNotFoundException("PayRun", payRunId.toString()));

        PayRunWorkflowRules.checkCanPrepare(run.getStatus());
        String before = run.getStatus();
        if (writeBatching != null) writeBatching.apply();

        // The tax year comes from the pay date, not from the label the run was created with: runs made before
        // this fix can carry a wrong label. The rules are loaded once, and a missing year stops the run before
        // anything is deleted or written.
        int taxYear = StatutoryYearRules.taxYearOf(run.getPayDate());
        StatutoryYearRules rules = rulesService.rulesFor(taxYear);
        java.util.Map<UUID, BigDecimal> allowanceMonthly = recurringEarnings == null ? java.util.Map.of() : recurringEarnings.monthlyFor(tenantId, run.getPeriodStart(), run.getPeriodEnd());
        java.util.Map<UUID, List<DeductionRules.Due>> agreedDue = deductions == null ? java.util.Map.of() : deductions.dueFor(tenantId, run.getId(), run.getPeriodEnd());
        java.util.Map<UUID, BigDecimal> travelShares = travelElections == null ? java.util.Map.of() : travelElections.shares(tenantId);

        // FIX 1.4: Idempotency — delete any existing payslips before re-processing
        // Prevents duplicate payslips if processing was retried after a partial failure
        List<HrPayslip> existing = payslipRepo.findByPayRun(payRunId);
        if (!existing.isEmpty()) {
            log.warn("Deleting {} existing payslips before re-processing pay run={}",
                    existing.size(), run.getPayRunNumber());
            payslipRepo.deleteAll(existing);
        }

        // A recalculation takes the run out of its month's EMP201 draft; the return is rebuilt below. One already filed is not touched.
        emp201Merge.detach(tenantId, run.getId());

        run.markProcessing();
        payRunRepo.save(run);

        // Approved pay and bank changes dated up to the end of the period take effect before anything is calculated.
        changeService.applyDue(tenantId, run.getPeriodEnd());

        List<HrEmployee> active = employeeRepo.findAllActiveList(tenantId);
        // Leavers are paid up to the day they left, and a person who joins part way through the period is paid from their start date.
        List<HrEmployee> employees = new java.util.ArrayList<>();
        java.util.Set<UUID> seen = new java.util.HashSet<>();
        for (HrEmployee e : active) if (seen.add(e.getId())) employees.add(e);
        for (HrEmployee e : employeeRepo.terminatedForPay(tenantId, run.getPeriodEnd(), PayPeriodRules.earliestLateLeaver(run.getPeriodStart()), run.getId()))
            if (seen.add(e.getId())) employees.add(e);
        employees.removeIf(e -> e.getStartDate() != null && e.getStartDate().isAfter(run.getPeriodEnd()));
        // A run limited to a pay group pays only that group's members.
        java.util.Set<UUID> groupMembers = costing == null ? null : costing.membersLimit(tenantId, run.getId());
        if (groupMembers != null) employees.removeIf(e -> !groupMembers.contains(e.getId()));
        if (employees.isEmpty())
            throw new IllegalStateException(groupMembers == null ? "No active employees found for this tenant" : "No employees are in the pay group this run is limited to");
        // Each person's cost centre is kept with the run as it is now, so a later move never changes it.
        if (costing != null) costing.snapshot(tenantId, run.getId(), employees.stream().map(HrEmployee::getId).toList());
        // Every month is worked out as a month, so weekly and fortnightly staff would be paid and taxed wrongly. The refusal rolls the whole
        // calculation back, so nothing is deleted or written.
        String notMonthly = PayRunSafetyRules.nonMonthlyProblem(employees.stream()
                .filter(e -> !PayRunSafetyRules.isMonthly(e.getPayFrequency()))
                .map(e -> e.getFullName() + " (" + e.getEmployeeNumber() + ", " + e.getPayFrequency() + ")").toList());
        if (notMonthly != null) throw new IllegalStateException(notMonthly);

        java.util.Set<LocalDate> holidays = new java.util.HashSet<>(holidayRepo.datesBetween(run.getPeriodStart(), run.getPeriodEnd()));
        Map<UUID, BigDecimal> unpaidDays = new java.util.HashMap<>();
        for (HrLeaveRequest r : leaveRepo.approvedUnpaidIn(tenantId, run.getPeriodStart(), run.getPeriodEnd()))
            unpaidDays.merge(r.getEmployeeId(), PayPeriodRules.unpaidDaysIn(r.getStartDate(), r.getEndDate(), r.isHalfDay(),
                    run.getPeriodStart(), run.getPeriodEnd(), holidays), BigDecimal::add);
        // Other leave the company has chosen not to pay in full: the share of each day that is not paid counts as unpaid days.
        java.util.Set<UUID> reducedLeave = new java.util.HashSet<>();
        var leaveRules = leavePayRules == null ? java.util.Map.<String, LeavePayRules.Rule>of() : leavePayRules.chosen(tenantId);
        java.util.List<String> reducedTypes = LeavePayRules.deductedTypes(leaveRules);
        if (!reducedTypes.isEmpty()) {
            for (HrLeaveRequest r : leaveRepo.approvedOfTypesIn(tenantId, reducedTypes, run.getPeriodStart(), run.getPeriodEnd())) {
                BigDecimal days = PayPeriodRules.unpaidDaysIn(r.getStartDate(), r.getEndDate(), r.isHalfDay(), run.getPeriodStart(), run.getPeriodEnd(), holidays);
                BigDecimal unpaid = days.multiply(LeavePayRules.deductedShare(r.getLeaveType(), leaveRules)).setScale(2, java.math.RoundingMode.HALF_UP);
                if (unpaid.signum() > 0) { unpaidDays.merge(r.getEmployeeId(), unpaid, BigDecimal::add); reducedLeave.add(r.getEmployeeId()); }
            }
        }

        List<String> warnings = new java.util.ArrayList<>();
        if (!reducedLeave.isEmpty())
            warnings.add("Leave the company pays at less than full pay (set in the leave pay rules) is part-deducted for " + reducedLeave.size()
                    + " employee(s). The deducted share appears as unpaid leave days on their payslips. Check the rules are still what you intend.");
        if (taxYear != run.getTaxYear())
            warnings.add("This run was labelled tax year " + run.getTaxYear() + " but its pay date falls in " + taxYear
                    + ". It was calculated under " + taxYear + ".");

        Map<UUID, MedicalSchemeRules.Members> members = medicalSchemeService.membersOn(tenantId, employees, run.getPayDate());
        // Taxable benefits in force on the last day of the period. They are not prorated for part months or unpaid leave.
        Map<UUID, BenefitRules.Monthly> benefits = benefitService.forRun(tenantId, run.getPeriodEnd());

        BigDecimal annualPayroll = employees.stream()
                .map(HrEmployee::getGrossSalary)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .multiply(BigDecimal.valueOf(12));

        // Approved overtime worked up to the end of the period that no other run has taken. Taken again from scratch on a recalculation.
        Map<UUID, List<HrOvertimeClaim>> overtime = overtimeService.takeFor(tenantId, run.getId(), run.getPeriodEnd());
        int waiting = overtimeService.waitingCount(tenantId, run.getPeriodEnd());
        if (waiting > 0)
            warnings.add(waiting + " overtime claim(s) worked in this period are still waiting for approval, so they are not in this run. "
                    + "They will be paid in a later run once approved.");
        if (!overtime.isEmpty())
            warnings.add("Overtime for " + overtime.size() + " employee(s) is included. PAYE treats each month's overtime as if it recurred every month "
                    + "(the periodic method), so it can be higher than the year turns out to need; it is corrected when the year is assessed.");

        // Bonuses and back pay entered and dated up to the end of the period that no other run has taken. Taken again from scratch on a recalculation.
        Map<UUID, List<HrPayAdjustment>> payItems = payAdjustmentService.takeFor(tenantId, run.getId(), run.getPeriodEnd());
        java.util.Set<UUID> onRun = employees.stream().map(HrEmployee::getId).collect(java.util.stream.Collectors.toSet());
        int stranded = (int) payItems.entrySet().stream().filter(en -> !onRun.contains(en.getKey())).mapToLong(en -> en.getValue().size()).sum();
        if (stranded > 0)
            warnings.add(stranded + " bonus or back pay item(s) belong to people who are not on this run, so they were not paid. They stay open for a later run.");

        BigDecimal runGross = BigDecimal.ZERO, runPaye = BigDecimal.ZERO;
        BigDecimal runUif   = BigDecimal.ZERO, runSdl  = BigDecimal.ZERO;
        BigDecimal runNet   = BigDecimal.ZERO;

        boolean averaging = settingsRepo != null && settingsRepo.findById(tenantId.getValue()).map(HrPayrollSettings::averaging).orElse(false);
        HrPayrollSettings settings = settingsRepo == null ? null : settingsRepo.findById(tenantId.getValue()).orElse(null);
        EtiRules.Table etiTable = settings != null && settings.isEtiEnabled() && etiService != null ? etiService.tableFor(run.getPayDate()).orElse(null) : null;
        if (settings != null && settings.isEtiEnabled() && etiTable == null)
            warnings.add("The employment tax incentive is switched on, but there is no ETI table for the pay date " + run.getPayDate() + ", so none was worked out.");
        BigDecimal runEti = BigDecimal.ZERO;
        if (averaging)
            warnings.add("PAYE on regular pay is worked out by the averaging method: the year to date is annualised and what was already paid is taken off. "
                    + "Bonuses, back pay and notice pay are taxed as annual payments on top.");

        // What each person was paid in earlier runs, read once for the whole company instead of once per payslip. The old payslips of this run were
        // deleted above; they are flushed first so these reads do not count them.
        Map<UUID, PayrollHistoryService.Ytd> ytdBy = null;
        Map<UUID, PayrollHistoryService.Regular> regularBy = null;
        Map<UUID, Long> etiBefore = null, etiSameMonth = null;
        if (history != null) {
            payslipRepo.flush();
            payRunRepo.flush();
            ytdBy = history.ytd(tenantId, taxYear);
            if (averaging) regularBy = history.regular(tenantId, taxYear, run.getPayDate(), run.getId());
            if (etiTable != null) {
                etiBefore = history.etiMonthsBefore(tenantId, run.getPayDate());
                etiSameMonth = history.etiClaimedInMonth(tenantId, run.getPeriodEnd().withDayOfMonth(1), run.getPeriodEnd().withDayOfMonth(run.getPeriodEnd().lengthOfMonth()), run.getId());
            }
        }

        for (HrEmployee emp : employees) {
            MedicalSchemeRules.Members m = members.get(emp.getId());
            if (m.assumed())
                warnings.add(PayRunPointRules.label(emp.getFullName(), emp.getEmployeeNumber()) + ": no medical scheme membership is on record, "
                        + "so the medical credit assumes the employee only. Record the membership to confirm it.");
            List<HrOvertimeClaim> claims = overtime.getOrDefault(emp.getId(), List.of());
            BigDecimal overtimePay = claims.stream().map(HrOvertimeClaim::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);

            // Pay for the period: the days employed less unpaid leave, and on a last pay the annual leave owing.
            String who = PayRunPointRules.label(emp.getFullName(), emp.getEmployeeNumber());
            PayPeriodRules.Pay pay = PayPeriodRules.pay(emp.getGrossSalary(), run.getPeriodStart(), run.getPeriodEnd(), holidays,
                    emp.getStartDate(), "TERMINATED".equals(emp.getStatus()) ? emp.getEndDate() : null,
                    unpaidDays.getOrDefault(emp.getId(), BigDecimal.ZERO));
            boolean finalPay = PayPeriodRules.isFinal(emp.getStatus(), emp.getEndDate(), run.getPeriodEnd());
            BigDecimal payoutDays = BigDecimal.ZERO, payout = BigDecimal.ZERO;
            if (finalPay) {
                payoutDays = leaveService.annualLeaveOwing(tenantId, emp, emp.getEndDate());
                payout = PayPeriodRules.leavePayout(emp.getGrossSalary(), payoutDays);
                warnings.add(who + ": last pay (left " + emp.getEndDate() + ")"
                        + (payout.signum() > 0 ? ", including " + payoutDays + " day(s) of annual leave paid out at " + payout + "." : ", no annual leave owing.")
                        + " Any bonus must be entered under Pay items.");
                String notice = NoticeRules.summary(emp.getEndType(), emp.getGrossSalary(), emp.getStartDate(), emp.getNoticeGivenOn(), emp.getEndDate());
                boolean noticeEntered = payItems.getOrDefault(emp.getId(), List.of()).stream().anyMatch(i -> PayAdjustmentRules.NOTICE_PAY.equals(i.getKind()));
                BigDecimal noticeOwed = NoticeRules.owedPay(emp.getEndType(), emp.getGrossSalary(), emp.getStartDate(), emp.getNoticeGivenOn(), emp.getEndDate());
                warnings.add(who + ": " + (notice != null ? notice : "how employment ended was not recorded, so notice pay was not worked out; check it by hand.")
                        + (noticeEntered ? " Pay in place of notice is entered and included."
                        : noticeOwed.signum() > 0 ? " It is not in this run: enter it under Pay items if it is owed." : ""));
                BigDecimal advanceDays = leaveService.annualLeaveAdvance(tenantId, emp, emp.getEndDate());
                if (advanceDays != null && advanceDays.signum() > 0) {
                    boolean recovered = payItems.getOrDefault(emp.getId(), List.of()).stream().anyMatch(i -> PayAdjustmentRules.RECOVERY.equals(i.getKind()) && LeaveAdvanceRules.DESCRIPTION.equals(i.getDescription()));
                    warnings.add(who + ": " + advanceDays + " day(s) of annual leave were taken before they were earned (about "
                            + LeaveAdvanceRules.amount(emp.getGrossSalary(), advanceDays) + ")."
                            + (recovered ? " A recovery is entered and is taken from net pay if it fits."
                            : " Nothing is taken off pay unless the employee's written agreement is recorded under Pay items."));
                }
            }
            if (pay.partPeriod() && !finalPay)
                warnings.add(who + ": paid " + pay.daysPaid() + " of " + pay.workingDays() + " working days"
                        + (pay.proration().signum() > 0 ? " (joined or left part way through)" : "") + ".");
            if (pay.unpaidDays().signum() > 0)
                warnings.add(who + ": " + pay.unpaidDays() + " day(s) of unpaid leave deducted (" + pay.unpaidAmount() + ").");
            BigDecimal travel = PayPeriodRules.share(emp.getTravelAllowance(), pay);
            BenefitRules.Monthly benefit = benefits.getOrDefault(emp.getId(), BenefitRules.Monthly.none());
            if (!benefit.isEmpty())
                warnings.add(who + ": taxable benefits of " + benefit.medical().add(benefit.retirement()).add(benefit.other())
                        + " a month (not paid in cash) are included in the income PAYE is worked out on.");
            List<HrPayAdjustment> items = payItems.getOrDefault(emp.getId(), List.of());
            BigDecimal bonus = PayAdjustmentService.total(items, PayAdjustmentRules.BONUS);
            BigDecimal backPay = PayAdjustmentService.total(items, PayAdjustmentRules.BACK_PAY);
            BigDecimal noticePay = PayAdjustmentService.total(items, PayAdjustmentRules.NOTICE_PAY);
            BigDecimal severance = PayAdjustmentService.total(items, PayAdjustmentRules.SEVERANCE);
            BigDecimal severanceTax = PayAdjustmentService.severanceTax(items);
            java.util.List<String> lumps = new ArrayList<>();
            if (bonus.signum() > 0) lumps.add("bonus " + bonus);
            if (backPay.signum() > 0) lumps.add("back pay " + backPay);
            if (noticePay.signum() > 0) lumps.add("pay in place of notice " + noticePay);
            if (payout.signum() > 0) lumps.add("annual leave paid out " + payout);
            if (!lumps.isEmpty())
                warnings.add(who + ": " + String.join(" and ", lumps)
                        + " included. Taxed by the annual-payment method: the extra tax the year bears once it is added to the annualised month.");
            if (severance.signum() > 0)
                warnings.add(who + ": severance " + severance + " is paid outside the monthly PAYE, UIF and SDL. The tax SARS directed (" + severanceTax
                        + ", directive " + PayAdjustmentService.severanceDirectives(items) + ") is taken from it and added to the PAYE on the EMP201.");
            PayrollEngine.Prior prior = null;
            if (averaging) {
                PayrollHistoryService.Regular earlier = regularBy == null ? null : regularBy.getOrDefault(emp.getId(), PayrollHistoryService.Regular.NONE);
                prior = new PayrollEngine.Prior(earlier != null ? earlier.taxable() : payslipRepo.sumRegularTaxable(emp.getId(), taxYear, run.getPayDate(), run.getId()),
                        earlier != null ? earlier.paye() : payslipRepo.sumRegularPaye(emp.getId(), taxYear, run.getPayDate(), run.getId()),
                        PayeAveragingRules.monthsElapsed(rules.effectiveFrom(), emp.getStartDate(), run.getPayDate()));
            }
            // A joiner or leaver's pension and medical aid deductions follow the days employed, like basic pay, so a part month does not take a
            // full month's deductions from a part month's pay. Unpaid leave does not reduce them.
            BigDecimal pension = PayPeriodRules.employedShare(emp.getPensionContribution(), pay);
            BigDecimal medicalAid = PayPeriodRules.employedShare(emp.getMedicalAidContribution(), pay);
            if (pay.proration().signum() != 0 && (nonZero(emp.getPensionContribution()) || nonZero(emp.getMedicalAidContribution())))
                warnings.add(who + ": pension and medical aid deductions are prorated for the days employed (pension " + pension + ", medical aid " + medicalAid + ").");
            BigDecimal ownTravelShare = travel.signum() > 0 ? travelShares.get(emp.getId()) : null;
            if (ownTravelShare != null)
                warnings.add(who + ": the taxable share of the travel allowance is " + TravelElectionRules.toPercent(ownTravelShare).stripTrailingZeros().toPlainString()
                        + "% (this person's own, not the tax year's).");
            // Recurring taxable allowances follow the days paid, like the travel allowance, and are part of the month's remuneration: they are added to
            // the pay PAYE, UIF and SDL are worked on, and shown on the payslip as other earnings, not as part of the basic salary.
            BigDecimal allowance = PayPeriodRules.share(allowanceMonthly.get(emp.getId()), pay);
            if (allowance.signum() > 0)
                warnings.add(who + ": recurring taxable allowances of " + allowance + " are included in the pay PAYE, UIF and SDL are worked on.");
            PayrollEngine.Calc calc = engine.calculate(emp, rules.withTravelTaxablePct(ownTravelShare), annualPayroll, m.count(), overtimePay,
                    new PayrollEngine.Period(pay.paid().add(allowance), travel, pension, payout,
                            benefit.medical(), benefit.retirement(), benefit.other(), bonus, backPay, noticePay, medicalAid), prior,
                    settings != null && settings.isSdlWideBase());
            PayrollEngine.PayrollResult result = calc.result();
            if (averaging && calc.regularPaye().compareTo(calc.periodicPaye()) != 0)
                warnings.add(who + ": PAYE on regular pay is " + calc.regularPaye() + " by the averaging method (the periodic method would give "
                        + calc.periodicPaye() + ").");

            HrPayslip slip = HrPayslip.create(tenantId, run.getId(), emp.getId(),
                    result.grossSalary().subtract(allowance), result.travelAllowance(),
                    result.medicalAid(), result.pension());
            slip.setRecurringEarnings(allowance);
            slip.setOvertimeAmount(overtimePay);
            slip.setBenefits(benefit.medical(), benefit.retirement(), benefit.other());
            slip.setBonusAndBackPay(bonus, backPay);
            slip.setNoticePay(noticePay);
            slip.setSeverance(severance, severanceTax, PayAdjustmentService.severanceDirectives(items));
            slip.setRegular(calc.regularTaxable(), calc.regularPaye());
            if (etiTable != null) {
                boolean idValid = emp.getIdNumber() != null && !emp.getIdNumber().isBlank()
                        && EmployeeRules.idProblem(EmployeeRules.normaliseId(emp.getIdNumber()), run.getPayDate()) == null;
                long sameMonth = etiSameMonth != null ? etiSameMonth.getOrDefault(emp.getId(), 0L)
                        : payslipRepo.etiClaimedInMonth(emp.getId(), run.getPeriodEnd().withDayOfMonth(1),
                        run.getPeriodEnd().withDayOfMonth(run.getPeriodEnd().lengthOfMonth()), run.getId());
                int used = emp.getEtiPriorMonths() + (int) (etiBefore != null ? etiBefore.getOrDefault(emp.getId(), 0L) : payslipRepo.etiMonthsBefore(emp.getId(), run.getPayDate()));
                EtiRules.Result eti = sameMonth > 0
                        ? new EtiRules.Result(BigDecimal.ZERO, null, "incentive already claimed for this month in another run")
                        : EtiRules.calculate(etiTable, emp.getDateOfBirth(), run.getPeriodEnd(), EtiRules.identityProblem(idValid, emp.getWorkPermitType(),
                                emp.getWorkPermitNumber(), emp.getWorkPermitExpiry(), emp.getPassportNumber() != null && !emp.getPassportNumber().isBlank(), run.getPeriodEnd()),
                                emp.getEtiExcludedReason(), used,
                                result.totalEarnings(), EtiRules.paidShare(pay.daysPaid(), pay.workingDays()));
                if (eti.qualifies()) {
                    slip.setEti(eti.amount(), eti.month());
                    runEti = runEti.add(eti.amount());
                    warnings.add(who + ": employment tax incentive " + eti.amount() + " (qualifying month " + eti.month() + " of 24). It reduces the PAYE on the EMP201, not the employee's pay.");
                } else if (emp.getDateOfBirth() != null && EtiRules.ageOn(emp.getDateOfBirth(), run.getPeriodEnd()) >= EtiRules.MIN_AGE
                        && EtiRules.ageOn(emp.getDateOfBirth(), run.getPeriodEnd()) <= EtiRules.MAX_AGE) {
                    warnings.add(who + ": no employment tax incentive this month: " + eti.why() + ".");
                }
            }
            slip.setPeriodPay(pay.workingDays(), pay.daysPaid(), pay.proration(), pay.unpaidDays(), pay.unpaidAmount());
            if (finalPay) { slip.setLeavePayout(payoutDays, payout); slip.markFinalPay(); }

            // FIX 1.5: Calculate YTD BEFORE save — slip.getId() is not yet in DB
            PayrollHistoryService.Ytd ytdBefore = ytdBy == null ? null : ytdBy.getOrDefault(emp.getId(), PayrollHistoryService.Ytd.NONE);
            BigDecimal ytdGross = ytdBefore != null ? ytdBefore.gross() : payslipRepo.sumYtdGross(emp.getId(), taxYear, slip.getId());
            BigDecimal ytdPaye  = ytdBefore != null ? ytdBefore.paye()  : payslipRepo.sumYtdPaye(emp.getId(), taxYear, slip.getId());
            BigDecimal ytdUif   = ytdBefore != null ? ytdBefore.uif()   : payslipRepo.sumYtdUif(emp.getId(), taxYear, slip.getId());

            slip.applyCalculations(
                    result.payeAmount(), result.uifEmployee(), result.uifEmployer(),
                    result.sdlAmount(), result.taxableIncome(), result.taxBeforeRebate(),
                    result.primaryRebate(), taxYear);
            slip.setUifBase(result.uifBase());

            // The credit taken off this month's PAYE, kept for the tax certificate (code 4116). It cannot exceed the
            // tax that is left after the rebates.
            BigDecimal taxAfterRebates = result.taxBeforeRebate().subtract(result.totalRebates()).max(BigDecimal.ZERO);
            slip.setMedicalTaxCredit(result.medicalTaxCredit().min(taxAfterRebates)
                    .divide(BigDecimal.valueOf(12), 2, java.math.RoundingMode.HALF_UP));

            // FIX 1.2: Replace reflection with direct setters on HrPayslip
            slip.setYtdGross(ytdGross.add(result.totalEarnings()));
            slip.setYtdPaye(ytdPaye.add(result.payeAmount()));
            slip.setYtdUif(ytdUif.add(result.uifEmployee()));

            // Overpayments are recovered from net pay, after tax, whole or not at all.
            List<HrPayAdjustment> recoveries = items.stream().filter(a -> PayAdjustmentRules.RECOVERY.equals(a.getKind()))
                    .sorted(java.util.Comparator.comparing(HrPayAdjustment::getCreatedAt)).toList();
            List<HrPayAdjustment> taken = new ArrayList<>(items.stream().filter(a -> !PayAdjustmentRules.RECOVERY.equals(a.getKind())).toList());
            BigDecimal recovered = BigDecimal.ZERO;
            List<Boolean> fits = PayAdjustmentRules.affordable(recoveries.stream().map(HrPayAdjustment::getAmount).toList(), slip.getNetPay());
            for (int i = 0; i < recoveries.size(); i++) {
                if (fits.get(i)) { taken.add(recoveries.get(i)); recovered = recovered.add(recoveries.get(i).getAmount()); }
                else warnings.add(who + ": the recovery of " + recoveries.get(i).getAmount() + " (" + recoveries.get(i).getDescription()
                        + ") was not taken because net pay is not enough. It stays open for the next run.");
            }
            if (recovered.signum() > 0) {
                slip.recover(recovered);
                warnings.add(who + ": " + recovered + " recovered from net pay (overpayment, after tax).");
            }

            // Agreed deductions (loans, dues, orders) come off what is left of net pay, after recoveries, in priority order. A deduction takes what
            // fits; the rest stays owing and is not added to the next instalment.
            List<DeductionRules.Due> dueNow = agreedDue.getOrDefault(emp.getId(), List.of());
            if (!dueNow.isEmpty()) {
                List<DeductionRules.Take> takes = DeductionRules.plan(dueNow, slip.getNetPay());
                BigDecimal agreedTotal = BigDecimal.ZERO;
                for (DeductionRules.Take t : takes) {
                    agreedTotal = agreedTotal.add(t.amount());
                    if (t.amount().signum() == 0)
                        warnings.add(who + ": the deduction \"" + t.description() + "\" (" + t.due() + ") was not taken because net pay is not enough. It stays owing.");
                    else if (t.partial())
                        warnings.add(who + ": only " + t.amount() + " of the " + t.due() + " due for \"" + t.description() + "\" was taken because net pay is not enough. The rest stays owing.");
                }
                if (agreedTotal.signum() > 0) {
                    slip.deductAgreed(agreedTotal);
                    deductions.record(tenantId, run.getId(), emp.getId(), takes);
                    warnings.add(who + ": " + agreedTotal + " of agreed deductions taken from net pay (after tax).");
                }
            }

            payslipRepo.save(slip);
            overtimeService.markTaken(claims, run.getId());
            payAdjustmentService.markTaken(taken, run.getId());

            runGross = runGross.add(result.totalEarnings()).add(severance);
            runPaye  = runPaye.add(result.payeAmount()).add(severanceTax);
            runUif   = runUif.add(result.uifEmployee()).add(result.uifEmployer());
            runSdl   = runSdl.add(result.sdlAmount());
            runNet   = runNet.add(slip.getNetPay());
        }

        run.prepared(runGross, runPaye, runUif, runSdl, runNet, employees.size(), actor);
        payRunRepo.save(run);
        eventRepo.save(HrPayRunEvent.of(tenantId.getValue(), run.getId(), "CALCULATED", before, run.getStatus(), actor,
                employees.size() + " payslips" + (warnings.isEmpty() ? "" : ", " + warnings.size() + " warnings")));

        HrEmp201 emp201 = emp201Merge.attach(tenantId, run);
        if (emp201.getEtiCarried().signum() > 0)
            warnings.add("The employment tax incentive worked out (" + emp201.getTotalEti().add(emp201.getEtiCarried()) + ") is more than the PAYE of this month's return, so "
                    + emp201.getEtiCarried() + " is carried forward, not claimed now.");

        log.info("Processed pay run={} taxYear={} employees={} gross={} paye={} uif={} sdl={} net={} warnings={}",
                run.getPayRunNumber(), taxYear, employees.size(), runGross, runPaye, runUif, runSdl, runNet, warnings.size());
        if (warningStore != null) {
            java.util.Map<String, UUID> pointLabels = new java.util.HashMap<>();
            for (HrEmployee pointEmp : employees) pointLabels.put(PayRunPointRules.label(pointEmp.getFullName(), pointEmp.getEmployeeNumber()), pointEmp.getId());
            warningStore.replace(tenantId, run.getId(), warnings, pointLabels);
        }
        return toPayRunResponse(run, warnings);
    }

    /** The points to check from the run's last calculation. Empty when it has not been calculated, or was calculated before they were kept. */
    @Transactional(readOnly = true)
    public List<String> getRunWarnings(TenantId tenantId, UUID payRunId) {
        payRunRepo.findByTenantAndId(tenantId, payRunId)
                .orElseThrow(() -> new ResourceNotFoundException("PayRun", payRunId.toString()));
        return warningStore == null ? List.of() : warningStore.list(tenantId, payRunId);
    }

    /** The points kept with the people they are about, so a payslip can show its own. Empty for a run calculated before they were kept this way. */
    @Transactional(readOnly = true)
    public java.util.Map<UUID, List<String>> getRunPointsByPerson(TenantId tenantId, UUID payRunId) {
        payRunRepo.findByTenantAndId(tenantId, payRunId)
                .orElseThrow(() -> new ResourceNotFoundException("PayRun", payRunId.toString()));
        return warningStore == null ? java.util.Map.of() : warningStore.listByPerson(tenantId, payRunId);
    }

    private static boolean nonZero(BigDecimal v) { return v != null && v.signum() != 0; }

    // ── Payslips ──────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<PayslipResponse> getPayRunPayslips(TenantId tenantId, UUID payRunId) {
        payRunRepo.findByTenantAndId(tenantId, payRunId)
                .orElseThrow(() -> new ResourceNotFoundException("PayRun", payRunId.toString()));
        return payslipRepo.findByPayRun(payRunId)
                .stream().map(s -> toPayslipResponse(s, tenantId)).toList();
    }

    @Transactional(readOnly = true)
    public List<PayslipResponse> getEmployeePayslips(TenantId tenantId, UUID employeeId) {
        return getEmployeePayslips(tenantId, employeeId, false);
    }

    /**
     * @param issuedOnly true for what an employee may see: payslips of finalised runs, and of runs issued before approval
     *                   existed. Payslips still being checked are not shown to the employee.
     */
    @Transactional(readOnly = true)
    public List<PayslipResponse> getEmployeePayslips(TenantId tenantId, UUID employeeId, boolean issuedOnly) {
        employeeRepo.findActiveById(tenantId, employeeId)
                .orElseThrow(() -> new ResourceNotFoundException("Employee", employeeId.toString()));
        List<HrPayslip> slips = payslipRepo.findByEmployee(employeeId);
        if (!slips.isEmpty()) {
            Map<UUID, String> status = new java.util.HashMap<>();
            payRunRepo.findAllById(slips.stream().map(HrPayslip::getPayRunId).distinct().toList())
                    .forEach(r -> status.put(r.getId(), r.getStatus()));
            // A cancelled run was never paid, so its payslips are not shown to anyone.
            slips = slips.stream()
                    .filter(sl -> !PayRunWorkflowRules.CANCELLED.equals(status.get(sl.getPayRunId())))
                    .filter(sl -> !issuedOnly || PayRunWorkflowRules.isIssued(status.get(sl.getPayRunId())))
                    .toList();
        }
        return slips.stream().map(sl -> toPayslipResponse(sl, tenantId)).toList();
    }

    // ── EMP201 ────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<Emp201Response> getEmp201s(TenantId tenantId) {
        List<HrEmp201> all = emp201Repo.findAllByTenant(tenantId);
        Set<UUID> issued = emp201Merge.issuedReturns(all);
        LocalDate today = LocalDate.now(java.time.ZoneId.of("Africa/Johannesburg"));
        return all.stream().map(e -> toEmp201Response(e, today, issued.contains(e.getId()))).toList();
    }

    // ── Mappers ───────────────────────────────────────────────────────────────

    private PayRunResponse toPayRunResponse(HrPayRun r, List<String> warnings) {
        return new PayRunResponse(r.getId(), r.getPayRunNumber(),
                r.getPeriodStart(), r.getPeriodEnd(), r.getPayDate(),
                r.getTaxYear(), r.getStatus(), r.getTotalGross(), r.getTotalPaye(),
                r.getTotalUif(), r.getTotalSdl(), r.getTotalNet(),
                r.getEmployeeCount(), r.getNotes(), r.getProcessedAt(), r.getCreatedAt(),
                r.getPreparedBy(), r.getPreparedAt(), r.getApprovedBy(), r.getApprovedAt(), r.getFinalisedBy(), r.getFinalisedAt(), warnings);
    }

    private PayslipResponse toPayslipResponse(HrPayslip s, TenantId tenantId) {
        HrEmployee emp = employeeRepo.findActiveById(tenantId, s.getEmployeeId())
                .orElse(null);
        String empName   = emp != null ? emp.getFullName()       : "Unknown";
        String empNumber = emp != null ? emp.getEmployeeNumber() : "—";
        String runNumber = payRunRepo.findById(s.getPayRunId())
                .map(HrPayRun::getPayRunNumber).orElse("—");
        return new PayslipResponse(s.getId(), s.getEmployeeId(), empName, empNumber,
                s.getPayRunId(), runNumber, s.getGrossSalary(), s.getOvertimeAmount(),
                s.getBonusAmount(), s.getTravelAllowance(), s.getTotalEarnings(),
                s.getPayeAmount(), s.getUifEmployee(), s.getMedicalAid(), s.getPension(),
                s.getTotalDeductions(), s.getUifEmployer(), s.getSdlAmount(),
                s.getNetPay(), s.getYtdGross(), s.getYtdPaye(),
                s.getTaxableIncome(), s.getTaxYear() != null ? s.getTaxYear() : 0,
                s.getCreatedAt(), s.getDaysInPeriod(), s.getDaysPaid(), s.getProrationAmount(), s.getUnpaidLeaveDays(), s.getUnpaidLeaveAmount(),
                s.getLeavePayoutDays(), s.getLeavePayoutAmount(), s.isFinalPay(),
                s.getEmployerMedical(), s.getEmployerRetirement(), s.getOtherFringe(), s.getBackPayAmount(), s.getNoticePayAmount(),
                s.getEtiAmount(), s.getEtiMonth(), s.getSeveranceAmount(), s.getSeveranceTax(), s.getSeveranceDirective());
    }

    private Emp201Response toEmp201Response(HrEmp201 e, LocalDate today, boolean runIssued) {
        return new Emp201Response(e.getId(), e.getPayRunId(),
                e.getPeriodStart(), e.getPeriodEnd(), e.getDueDate(),
                e.getTotalPaye(), e.getTotalUif(), e.getTotalSdl(),
                e.getTotalPayable(), e.getStatus(), e.getSubmittedAt(), e.getCreatedAt(),
                e.getPaymentRef(), e.getPaidOn(), e.getPaidAmount(),
                Emp201Rules.overdue(e.getStatus(), e.getDueDate(), today), Emp201Rules.late(e.getPaidOn(), e.getDueDate()), runIssued,
                e.getTotalEti(), e.getEtiCarried());
    }
}