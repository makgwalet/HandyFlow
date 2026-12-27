package za.co.handyflow.platform.hr.application.internal;

import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.Measure;
import za.co.handyflow.platform.shared.Measure.Good;
import za.co.handyflow.platform.shared.Measure.Kind;
import za.co.handyflow.platform.shared.Measure.Period;
import za.co.handyflow.platform.shared.Measure.Scope;
import za.co.handyflow.platform.shared.Measure.Shown;
import za.co.handyflow.platform.shared.Measure.Sum;
import za.co.handyflow.platform.shared.Measure.Unit;
import za.co.handyflow.platform.shared.MeasureSource;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The HR measures of audit tab 7. HR keeps no branch on an employee, so every one of them covers the whole company and is not shown to somebody whose HR role is for some
 * branches. Names are shown to people who may see every employee ({@code HrAccess.seesAll}) and pay to people with a compensation right, as in the HR reports.
 */
@Component
public class HrMeasures implements MeasureSource {

    static final int PERMIT_DAYS = 60;
    /** {@code HrAccess.seesAll} */
    private static final String[] NAMES = {"HR_READ", "HR_MANAGE", "PAYROLL_RUN", "PAYROLL_PREPARE", "PAYROLL_APPROVE"};
    /** {@code HrAccess.compensation} */
    private static final String[] PAY = {"HR_COMPENSATION_READ", "HR_COMPENSATION_MANAGE", "HR_COMPENSATION_APPROVE"};
    private static final String[] READERS = {"HR_REPORT_READ", "HR_READ", "HR_MANAGE"};

    private static final String WORDS = "initcap(replace(%s, '_', ' '))", PERSON = "e.first_name || ' ' || e.last_name", DEPARTMENT = "COALESCE(NULLIF(e.department, ''), 'No department')";

    @Override
    public Set<UUID> places(TenantId tenant, UUID person, Measure measure) { return null; }

    @Override
    public List<Measure> measures() {
        return List.of(
                new Measure("hr.leave-waiting", "Leave awaiting approval").question("Who is waiting for an answer about leave?").rank(11)
                        .is(Kind.OPERATIONAL, Unit.COUNT, Period.NOW, Scope.WHOLE_COMPANY, Sum.COUNT, Good.LESS).needs("HR_REPORT_READ", "HR_READ", "HR_MANAGE", "LEAVE_APPROVE").oldestFirst().screen("/hr/leave")
                        .source("Leave requests", "Requests that nobody has approved, rejected or cancelled")
                        .parts("Kind of leave")
                        .rows("""
                            SELECT l.id::text AS row_id, (l.created_at::timestamptz AT TIME ZONE :zone)::date AS day, NULL::uuid AS place, %s AS part, l.days_requested AS a, NULL::numeric AS b, '/hr/leave' AS link,
                                   (l.created_at::timestamptz AT TIME ZONE :zone)::date AS asked, %s AS person, %s AS department, l.start_date AS first_day, l.end_date AS last_day, l.days_requested AS days
                              FROM hr_leave_requests l JOIN hr_employees e ON e.id = l.employee_id WHERE l.tenant_id = :tenant AND l.status = 'PENDING'""".formatted(WORDS.formatted("l.leave_type"), PERSON, DEPARTMENT))
                        .recorded("SELECT 1 FROM hr_leave_requests WHERE tenant_id = :tenant", "No data yet. Nobody has asked for leave")
                        .column("asked", "Asked on", Shown.DAY).column("person", "Employee", Shown.TEXT, NAMES).column("department", "Department", Shown.TEXT).column("part", "Kind", Shown.TEXT).column("first_day", "From", Shown.DAY).column("last_day", "To", Shown.DAY).column("days", "Days", Shown.NUMBER),

                new Measure("hr.payroll-cost", "Payroll cost").question("What did we pay for our people, against last month?").rank(31).comparedWithWholePeriod()
                        .is(Kind.FINANCIAL, Unit.MONEY, Period.RANGE, Scope.WHOLE_COMPANY, Sum.A, Good.NEITHER).needs(READERS).needs(PAY).screen("/hr/payroll")
                        .source("Payslips in finalised pay runs, by pay day", "Earnings plus the employer's part of UIF and the skills levy")
                        .parts("Department")
                        .rows("""
                            SELECT p.id::text AS row_id, r.pay_date AS day, NULL::uuid AS place, %s AS part, p.total_earnings + p.uif_employer + p.sdl_amount AS a, NULL::numeric AS b, '/hr/payroll' AS link,
                                   r.pay_date AS paid_on, r.pay_run_number AS run, %s AS person, p.total_earnings AS earnings, p.uif_employer + p.sdl_amount AS levies, p.total_earnings + p.uif_employer + p.sdl_amount AS cost
                              FROM hr_payslips p JOIN hr_pay_runs r ON r.id = p.pay_run_id JOIN hr_employees e ON e.id = p.employee_id
                             WHERE r.tenant_id = :tenant AND r.status IN ('FINALISED', 'COMPLETED') AND r.pay_date BETWEEN :from AND :to""".formatted(DEPARTMENT, PERSON))
                        .recorded("SELECT 1 WHERE FALSE", "No data yet. No pay run was finalised in this period")
                        .column("paid_on", "Pay day", Shown.DAY).column("run", "Pay run", Shown.TEXT).column("person", "Employee", Shown.TEXT, NAMES).column("part", "Department", Shown.TEXT).column("earnings", "Earnings", Shown.MONEY).column("levies", "UIF and SDL", Shown.MONEY).column("cost", "Cost", Shown.MONEY),

                new Measure("hr.turnover", "Staff turnover").question("What share of our people left?").rank(41)
                        .is(Kind.MANAGEMENT, Unit.PERCENT, Period.RANGE, Scope.WHOLE_COMPANY, Sum.PERCENT_OF_BASE, Good.LESS).needs(READERS).screen("/hr/hr-reports")
                        .source("Employees whose last day is in the period", "People who left, divided by the average of the people at the start and at the end. As in the Workforce report, not scaled to a year")
                        .parts("Reason")
                        .rows("""
                            SELECT e.id::text AS row_id, e.end_date AS day, NULL::uuid AS place, COALESCE(NULLIF(%s, ''), 'Not recorded') AS part, 1::numeric AS a, NULL::numeric AS b, '/hr/employees' AS link,
                                   e.end_date AS last_day, %s AS person, %s AS department, e.start_date AS first_day
                              FROM hr_employees e WHERE e.tenant_id = :tenant AND e.deleted_at IS NULL AND e.end_date BETWEEN :from AND :to""".formatted(WORDS.formatted("e.termination_reason"), PERSON, DEPARTMENT))
                        .base("""
                            SELECT (count(*) FILTER (WHERE start_date < :from AND (end_date IS NULL OR end_date >= :from)) + count(*) FILTER (WHERE start_date <= :to AND (end_date IS NULL OR end_date > :to))) / 2.0
                              FROM hr_employees WHERE tenant_id = :tenant AND deleted_at IS NULL""")
                        .recorded("SELECT 1 FROM hr_employees WHERE tenant_id = :tenant AND deleted_at IS NULL AND start_date <= :to", "No data yet. Add your employees first")
                        .column("last_day", "Last day", Shown.DAY).column("person", "Employee", Shown.TEXT, NAMES).column("department", "Department", Shown.TEXT).column("part", "Reason", Shown.TEXT).column("first_day", "Started", Shown.DAY),

                new Measure("hr.absence", "Sick days").question("How many days were people off sick?").rank(42)
                        .is(Kind.MANAGEMENT, Unit.DAYS, Period.RANGE, Scope.WHOLE_COMPANY, Sum.A, Good.LESS).needs(READERS).screen("/hr/leave")
                        .source("Approved sick leave that started in the period", "Days off, added up. As in the Time and leave report")
                        .parts("Department")
                        .rows("""
                            SELECT l.id::text AS row_id, l.start_date AS day, NULL::uuid AS place, %s AS part, l.days_requested AS a, NULL::numeric AS b, '/hr/leave' AS link,
                                   l.start_date AS first_day, l.end_date AS last_day, %s AS person, l.days_requested AS days, CASE WHEN l.medical_certificate THEN 'Yes' ELSE 'No' END AS certificate
                              FROM hr_leave_requests l JOIN hr_employees e ON e.id = l.employee_id
                             WHERE l.tenant_id = :tenant AND l.status = 'APPROVED' AND l.leave_type = 'SICK' AND l.start_date BETWEEN :from AND :to""".formatted(DEPARTMENT, PERSON))
                        .recorded("SELECT 1 FROM hr_leave_requests WHERE tenant_id = :tenant AND status = 'APPROVED' AND start_date <= :to", "No data yet. No leave has been recorded")
                        .column("first_day", "From", Shown.DAY).column("last_day", "To", Shown.DAY).column("person", "Employee", Shown.TEXT, NAMES).column("part", "Department", Shown.TEXT).column("days", "Days", Shown.NUMBER).column("certificate", "Certificate", Shown.TEXT, NAMES),

                new Measure("hr.emp201-due", "EMP201 due").question("Which EMP201 payments does SARS still expect?").rank(51)
                        .is(Kind.COMPLIANCE, Unit.MONEY, Period.NOW, Scope.WHOLE_COMPANY, Sum.A, Good.LESS).needs(READERS).needs(PAY).oldestFirst().screen("/hr/compliance")
                        .source("EMP201 returns", "What is payable on returns that are not marked as paid")
                        .parts("State", "Late", "Still in time")
                        .rows("""
                            SELECT x.id::text AS row_id, x.due_date AS day, NULL::uuid AS place, CASE WHEN x.due_date < :today THEN 'Late' ELSE 'Still in time' END AS part, x.total_payable AS a, NULL::numeric AS b, '/hr/compliance' AS link,
                                   x.due_date AS pay_by, x.period_end AS period_end, initcap(x.status) AS status, x.total_paye AS paye, x.total_uif AS uif, x.total_sdl AS sdl, x.total_payable AS payable
                              FROM hr_emp201 x WHERE x.tenant_id = :tenant AND x.status <> 'PAID'""")
                        .recorded("SELECT 1 FROM hr_emp201 WHERE tenant_id = :tenant", "No data yet. No EMP201 has been made")
                        .column("pay_by", "Pay by", Shown.DAY).column("period_end", "Month ending", Shown.DAY).column("status", "Return", Shown.TEXT).column("paye", "PAYE", Shown.MONEY).column("uif", "UIF", Shown.MONEY).column("sdl", "SDL", Shown.MONEY).column("payable", "Payable", Shown.MONEY),

                new Measure("hr.work-permits-expiring", "Work permits expiring").question("Whose work permit ends within %d days, or has ended?".formatted(PERMIT_DAYS)).rank(61)
                        .is(Kind.COMPLIANCE, Unit.COUNT, Period.NOW, Scope.WHOLE_COMPANY, Sum.COUNT, Good.LESS).needs(READERS).oldestFirst().screen("/hr/employees")
                        .source("Employees with a work permit", "People who still work here and whose permit ends soon or has ended")
                        .parts("State", "Ended", "Ends soon")
                        .rows("""
                            SELECT e.id::text AS row_id, e.work_permit_expiry AS day, NULL::uuid AS place, CASE WHEN e.work_permit_expiry < :today THEN 'Ended' ELSE 'Ends soon' END AS part, NULL::numeric AS a, NULL::numeric AS b, '/hr/employees' AS link,
                                   e.work_permit_expiry AS last_day, %s AS person, %s AS department, e.work_permit_type AS kind
                              FROM hr_employees e WHERE e.tenant_id = :tenant AND e.deleted_at IS NULL AND e.status <> 'TERMINATED' AND e.work_permit_expiry <= :today + %d""".formatted(PERSON, DEPARTMENT, PERMIT_DAYS))
                        .recorded("SELECT 1 FROM hr_employees WHERE tenant_id = :tenant AND deleted_at IS NULL AND work_permit_expiry IS NOT NULL", "No data yet. No employee has a work permit on record")
                        .column("last_day", "Last day", Shown.DAY).column("person", "Employee", Shown.TEXT, NAMES).column("department", "Department", Shown.TEXT).column("kind", "Permit", Shown.TEXT, NAMES));
    }
}
