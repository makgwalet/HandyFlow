package za.co.handyflow.platform.hr.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.hr.domain.model.HrEmp201;
import za.co.handyflow.platform.hr.domain.model.HrEmployee;
import za.co.handyflow.platform.hr.domain.model.HrPayRun;
import za.co.handyflow.platform.hr.domain.model.HrPayslip;
import za.co.handyflow.platform.hr.domain.model.UifDeclarationRules;
import za.co.handyflow.platform.hr.domain.model.UifDeclarationRules.Line;
import za.co.handyflow.platform.hr.domain.repository.HrEmp201Repository;
import za.co.handyflow.platform.hr.domain.repository.HrEmployeeRepository;
import za.co.handyflow.platform.hr.domain.repository.HrPayslipRepository;
import za.co.handyflow.platform.hr.dto.UifDeclarationDtos;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.StatutoryYearRules;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;

/**
 * The monthly UIF declaration file for one EMP201 (HR audit 3.14). Built only once every pay run behind the return is finalised, for people who may
 * export payroll. It holds ID numbers, so it is never cached and nothing here logs a value. The file is for a person to check and submit: nothing is
 * sent from here.
 * <p>
 * Payslips made from V1465 keep the remuneration UIF was worked out on. For older ones it is derived from the UIF taken and the year's rate (and the
 * check says how many). A person whose figure does not give back the UIF on the payslips is listed as a problem.
 */
@Service
@RequiredArgsConstructor
public class UifDeclarationService {

    private final JdbcTemplate jdbc;
    private final HrEmp201Repository returns;
    private final Emp201Merge merge;
    private final HrPayslipRepository payslips;
    private final HrEmployeeRepository employees;
    private final StatutoryRulesService rules;

    public record File(String filename, String content, UifDeclarationDtos.Check check) {}

    // ---- settings ----

    @Transactional(readOnly = true)
    public UifDeclarationDtos.Settings settings(TenantId tenantId) {
        List<UifDeclarationDtos.Settings> rows = jdbc.query(
                "SELECT uif_reference, paye_number, contact_person, contact_phone, contact_email, set_at FROM hr_uif_declaration_settings WHERE tenant_id = ?",
                (rs, i) -> new UifDeclarationDtos.Settings(true, rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5),
                        rs.getTimestamp(6) == null ? null : rs.getTimestamp(6).toLocalDateTime()), tenantId.getValue());
        return rows.isEmpty() ? new UifDeclarationDtos.Settings(false, null, null, null, null, null, null) : rows.get(0);
    }

    @Transactional
    public UifDeclarationDtos.Settings save(TenantId tenantId, UifDeclarationDtos.SetSettings req, UUID by) {
        String ref = UifDeclarationRules.normaliseReference(req.uifReference());
        String why = UifDeclarationRules.referenceProblem(req.uifReference());
        if (why == null) why = UifDeclarationRules.payeProblem(req.payeNumber());
        if (why == null) why = UifDeclarationRules.contactProblem(req.contactPerson(), req.contactPhone(), req.contactEmail());
        if (why == null) why = UifDeclarationRules.reasonProblem(req.reason());
        if (why != null) throw new IllegalArgumentException(why);
        UifDeclarationDtos.Settings old = settings(tenantId);
        String paye = req.payeNumber() == null || req.payeNumber().isBlank() ? null : req.payeNumber().trim();
        String email = req.contactEmail() == null || req.contactEmail().isBlank() ? null : req.contactEmail().trim();
        jdbc.update("""
                INSERT INTO hr_uif_declaration_settings (tenant_id, uif_reference, paye_number, contact_person, contact_phone, contact_email, set_by, set_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, NOW())
                ON CONFLICT (tenant_id) DO UPDATE SET uif_reference = EXCLUDED.uif_reference, paye_number = EXCLUDED.paye_number,
                    contact_person = EXCLUDED.contact_person, contact_phone = EXCLUDED.contact_phone, contact_email = EXCLUDED.contact_email,
                    set_by = EXCLUDED.set_by, set_at = NOW()
                """, tenantId.getValue(), ref, paye, req.contactPerson().trim(), req.contactPhone().trim(), email, by);
        UifDeclarationDtos.Settings now = settings(tenantId);
        jdbc.update("INSERT INTO hr_uif_declaration_settings_history (tenant_id, old_values, new_values, reason, changed_by) VALUES (?, ?, ?, ?, ?)",
                tenantId.getValue(), old.set() ? describe(old) : null, describe(now), req.reason().trim(), by);
        return now;
    }

    private static String describe(UifDeclarationDtos.Settings s) {
        return "UIF ref " + s.uifReference() + ", PAYE " + (s.payeNumber() == null ? "none" : s.payeNumber()) + ", contact " + s.contactPerson() + ", " + s.contactPhone()
                + (s.contactEmail() == null ? "" : ", " + s.contactEmail());
    }

    // ---- the file ----

    @Transactional(readOnly = true)
    public File build(TenantId tenantId, UUID emp201Id, boolean live, int fileNumber) {
        String bad = UifDeclarationRules.fileNumberProblem(fileNumber);
        if (bad != null) throw new IllegalArgumentException(bad);
        UifDeclarationDtos.Settings st = settings(tenantId);
        if (!st.set()) throw new IllegalStateException("Enter the company's UIF reference number and contact details for the declaration first.");
        HrEmp201 emp201 = returns.findByTenantAndId(tenantId, emp201Id).orElseThrow(() -> new ResourceNotFoundException("EMP201", emp201Id.toString()));
        if (!merge.allIssued(tenantId, emp201))
            throw new IllegalStateException("The UIF declaration can be made once the pay runs behind this EMP201 have been finalised.");
        List<UUID> runIds = merge.runsOf(tenantId, emp201).stream().filter(r -> !"CANCELLED".equals(r.getStatus())).map(HrPayRun::getId).toList();
        List<HrPayslip> slips = runIds.isEmpty() ? List.of() : payslips.findByPayRuns(runIds);

        Map<UUID, BigDecimal[]> sums = new LinkedHashMap<>();   // earnings, base, uif employee, uif employer
        Map<UUID, Boolean> agrees = new HashMap<>();
        Map<Integer, StatutoryYearRules> byYear = new HashMap<>();
        int derived = 0;
        for (HrPayslip s : slips) {
            BigDecimal[] t = sums.computeIfAbsent(s.getEmployeeId(), k -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO});
            BigDecimal ee = nz(s.getUifEmployee()), er = nz(s.getUifEmployer());
            t[0] = t[0].add(nz(s.getTotalEarnings())); t[2] = t[2].add(ee); t[3] = t[3].add(er);
            boolean ok = true;
            BigDecimal base = BigDecimal.ZERO;
            if (s.getUifBase() != null) {
                // Recorded when the payslip was made: exact. It must still give back the UIF on the payslip.
                base = s.getUifBase();
                StatutoryYearRules r = s.getTaxYear() == null ? null : byYear.computeIfAbsent(s.getTaxYear(), rules::rulesFor);
                ok = r != null && base.multiply(r.uifRateEmployee()).setScale(2, RoundingMode.HALF_UP).compareTo(ee) == 0
                        && base.multiply(r.uifRateEmployer()).setScale(2, RoundingMode.HALF_UP).compareTo(er) == 0;
            } else if (ee.signum() != 0 || er.signum() != 0) {
                derived++;
                StatutoryYearRules r = s.getTaxYear() == null ? null : byYear.computeIfAbsent(s.getTaxYear(), rules::rulesFor);
                if (r == null || r.uifRateEmployee() == null || r.uifRateEmployee().signum() <= 0) ok = false;
                else {
                    base = ee.divide(r.uifRateEmployee(), 2, RoundingMode.HALF_UP);
                    ok = base.multiply(r.uifRateEmployee()).setScale(2, RoundingMode.HALF_UP).compareTo(ee) == 0
                            && base.multiply(r.uifRateEmployer()).setScale(2, RoundingMode.HALF_UP).compareTo(er) == 0;
                }
            }
            t[1] = t[1].add(base);
            agrees.merge(s.getEmployeeId(), ok, (a, b) -> a && b);
        }
        Map<UUID, HrEmployee> byId = new HashMap<>();
        for (HrEmployee e : employees.findAllById(sums.keySet())) if (tenantId.getValue().equals(e.getTenantId())) byId.put(e.getId(), e);

        List<Line> lines = new ArrayList<>();
        sums.forEach((id, t) -> {
            HrEmployee e = byId.get(id);
            lines.add(new Line(e == null ? "" : e.getEmployeeNumber(), e == null ? null : e.getIdNumber(), e == null ? null : e.getPassportNumber(),
                    e == null ? "(not found)" : e.getLastName(), e == null ? "" : e.getFirstName(), e == null ? null : e.getDateOfBirth(),
                    e == null ? null : e.getStartDate(), e == null ? null : e.getEndDate(), e == null ? null : e.getStatus(), e == null ? null : e.getEndType(),
                    t[0], t[1], t[2], t[3], agrees.getOrDefault(id, true)));
        });
        lines.sort(Comparator.comparing((Line l) -> String.valueOf(l.lastName()).toLowerCase()).thenComparing(l -> String.valueOf(l.firstName()).toLowerCase()));

        UifDeclarationRules.Settings settings = new UifDeclarationRules.Settings(st.uifReference(), st.payeNumber(), st.contactPerson(), st.contactPhone(), st.contactEmail());
        LocalDate monthEnd = emp201.getPeriodEnd();
        UifDeclarationRules.Declaration d = UifDeclarationRules.build(settings, monthEnd, live, lines);
        boolean agreesWith201 = d.totalUif().compareTo(nz(emp201.getTotalUif()).setScale(2, RoundingMode.HALF_UP)) == 0;
        String filename = UifDeclarationRules.filename(st.uifReference(), fileNumber);
        List<String> problems = new ArrayList<>(d.problems());
        if (derived > 0) problems.add(derived + " payslips were made before the remuneration subject to UIF was kept with them, so it is worked out from the UIF on them and can be out by under a rand.");
        return new File(filename, d.content(), new UifDeclarationDtos.Check(filename, d.employees(), d.totalRemuneration(), d.totalSubject(), d.totalUif(), agreesWith201, problems));
    }

    private static BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }
}
