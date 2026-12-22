package za.co.handyflow.platform.hr.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.hr.domain.model.HrEmp201;
import za.co.handyflow.platform.hr.domain.model.HrEmployee;
import za.co.handyflow.platform.hr.domain.model.HrPayRun;
import za.co.handyflow.platform.hr.domain.model.HrPayslip;
import za.co.handyflow.platform.hr.domain.model.UifWorksheetRules;
import za.co.handyflow.platform.hr.domain.repository.HrEmp201Repository;
import za.co.handyflow.platform.hr.domain.repository.HrEmployeeRepository;
import za.co.handyflow.platform.hr.domain.repository.HrPayslipRepository;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.*;

/** The UIF worksheet for one EMP201: the people paid in its pay runs, with their UIF. Only once every run behind the return has been finalised. */
@Service
@RequiredArgsConstructor
public class UifWorksheetService {

    private final HrEmp201Repository returns;
    private final Emp201Merge merge;
    private final HrPayslipRepository payslips;
    private final HrEmployeeRepository employees;

    public record Worksheet(String filename, String csv, boolean agreesWithEmp201) {}

    @Transactional(readOnly = true)
    public Worksheet build(TenantId tenantId, UUID emp201Id) {
        HrEmp201 emp201 = returns.findByTenantAndId(tenantId, emp201Id).orElseThrow(() -> new ResourceNotFoundException("EMP201", emp201Id.toString()));
        if (!merge.allIssued(tenantId, emp201))
            throw new IllegalStateException("The UIF worksheet can be downloaded once the pay runs behind this EMP201 have been finalised.");
        List<UUID> runIds = merge.runsOf(tenantId, emp201).stream().filter(r -> !"CANCELLED".equals(r.getStatus())).map(HrPayRun::getId).toList();
        List<HrPayslip> slips = runIds.isEmpty() ? List.of() : payslips.findByPayRuns(runIds);

        Map<UUID, BigDecimal[]> sums = new LinkedHashMap<>();   // earnings, uif employee, uif employer
        for (HrPayslip s : slips) {
            BigDecimal[] t = sums.computeIfAbsent(s.getEmployeeId(), k -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO});
            t[0] = t[0].add(nz(s.getTotalEarnings())); t[1] = t[1].add(nz(s.getUifEmployee())); t[2] = t[2].add(nz(s.getUifEmployer()));
        }
        Map<UUID, HrEmployee> byId = new HashMap<>();
        for (HrEmployee e : employees.findAllById(sums.keySet())) if (tenantId.getValue().equals(e.getTenantId())) byId.put(e.getId(), e);

        List<UifWorksheetRules.Line> lines = new ArrayList<>();
        sums.forEach((id, t) -> {
            HrEmployee e = byId.get(id);
            lines.add(new UifWorksheetRules.Line(e == null ? "" : e.getEmployeeNumber(), e == null ? "(not found)" : e.getLastName(), e == null ? "" : e.getFirstName(),
                    e == null ? null : e.getIdNumber(), e == null ? null : e.getPassportNumber(), e == null ? null : e.getStartDate(), e == null ? null : e.getEndDate(),
                    t[0], t[1], t[2]));
        });
        lines.sort(Comparator.comparing((UifWorksheetRules.Line l) -> String.valueOf(l.lastName()).toLowerCase()).thenComparing(l -> String.valueOf(l.firstName()).toLowerCase()));
        return new Worksheet(UifWorksheetRules.filename(emp201.getPeriodEnd()), UifWorksheetRules.csv(lines), UifWorksheetRules.agreesWith(lines, emp201.getTotalUif()));
    }

    private static BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }
}
