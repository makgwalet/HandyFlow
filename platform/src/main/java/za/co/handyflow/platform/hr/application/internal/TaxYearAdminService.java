package za.co.handyflow.platform.hr.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.hr.domain.model.TaxYearOutlookRules;
import za.co.handyflow.platform.hr.domain.model.TaxYearRules;
import za.co.handyflow.platform.hr.dto.TaxYearDetailResponse;
import za.co.handyflow.platform.hr.dto.TaxYearDraftRequest;
import za.co.handyflow.platform.hr.dto.TaxYearOutlookResponse;
import za.co.handyflow.platform.shared.ResourceNotFoundException;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Entering and approving a tax year. The figures are national. A year is saved as a DRAFT, which payroll never uses, and becomes usable
 * only when a second administrator approves it. An approved year is locked in the database (V1451). Nothing here invents a figure.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class TaxYearAdminService {

    private final JdbcTemplate jdbc;
    private final StatutoryRulesService rules;

    @Transactional(readOnly = true)
    public List<TaxYearDetailResponse> list() {
        List<Integer> years = jdbc.queryForList("SELECT tax_year FROM hr_statutory_tax_years ORDER BY tax_year DESC", Integer.class);
        List<TaxYearDetailResponse> out = new ArrayList<>();
        for (int y : years) out.add(detail(y));
        return out;
    }

    @Transactional(readOnly = true)
    public TaxYearDetailResponse get(int taxYear) { return detail(taxYear); }

    /** Saves a year as a draft, replacing an earlier draft of the same year. An approved year cannot be replaced. */
    @Transactional
    public TaxYearDetailResponse saveDraft(TaxYearDraftRequest r, UUID adminId) {
        if (adminId == null) throw new IllegalArgumentException("The administrator could not be identified.");
        TaxYearRules.Draft draft = draftOf(r);
        List<String> problems = TaxYearRules.problems(draft);
        if (!problems.isEmpty()) throw new IllegalArgumentException(String.join(" ", problems));
        String status = jdbc.query("SELECT status FROM hr_statutory_tax_years WHERE tax_year = ?", rs -> rs.next() ? rs.getString(1) : null, r.taxYear());
        if ("APPROVED".equals(status)) throw new IllegalStateException("Tax year " + r.taxYear() + " is already approved and cannot be replaced.");
        if (status != null) clear(r.taxYear());
        jdbc.update("""
                INSERT INTO hr_statutory_tax_years (tax_year, label, effective_from, effective_to, uif_monthly_ceiling, uif_rate_employee, uif_rate_employer,
                    sdl_rate, sdl_threshold, retirement_cap_amount, retirement_cap_pct, travel_taxable_pct, mtc_taxpayer, mtc_first_dependant, mtc_additional,
                    status, source_note, prepared_by, prepared_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'DRAFT', ?, ?, now())
                """, r.taxYear(), TaxYearRules.label(r.taxYear()), TaxYearRules.startOf(r.taxYear()), TaxYearRules.endOf(r.taxYear()),
                r.uifMonthlyCeiling(), r.uifRateEmployee(), r.uifRateEmployer(), r.sdlRate(), r.sdlThreshold(),
                r.retirementCapAmount(), r.retirementCapPct(), r.travelTaxablePct(), r.mtcTaxpayer(), r.mtcFirstDependant(), r.mtcAdditional(),
                r.sourceNote().trim(), adminId);
        for (TaxYearDetailResponse.Bracket b : r.brackets())
            jdbc.update("INSERT INTO hr_tax_tables (tax_year, income_from, income_to, base_tax, marginal_rate) VALUES (?, ?, ?, ?, ?)",
                    r.taxYear(), b.from(), b.to(), b.baseTax(), b.ratePercent());
        jdbc.update("INSERT INTO hr_tax_rebates (tax_year, rebate_type, amount) VALUES (?, 'PRIMARY', ?), (?, 'SECONDARY', ?), (?, 'TERTIARY', ?)",
                r.taxYear(), r.primaryRebate(), r.taxYear(), r.secondaryRebate(), r.taxYear(), r.tertiaryRebate());
        log.info("Tax year {} saved as a draft by admin={}", r.taxYear(), adminId);
        return detail(r.taxYear());
    }

    /** Approves a draft. The approver must be a different person from the one who entered it, and the figures are checked again as stored. */
    @Transactional
    public TaxYearDetailResponse approve(int taxYear, UUID adminId, String note) {
        TaxYearDetailResponse d = detail(taxYear);
        if (!"DRAFT".equals(d.status())) throw new IllegalStateException("Tax year " + taxYear + " is not waiting for approval.");
        String why = TaxYearRules.approvalProblem(d.preparedBy(), adminId, note);
        if (why != null) throw new IllegalStateException(why);
        if (!d.problems().isEmpty()) throw new IllegalStateException("These figures cannot be approved yet: " + String.join(" ", d.problems()));
        jdbc.update("UPDATE hr_statutory_tax_years SET status = 'APPROVED', approved_by = ?, approved_at = now(), approval_note = ? WHERE tax_year = ? AND status = 'DRAFT'",
                adminId, note.trim(), taxYear);
        log.info("Tax year {} approved by admin={} (entered by admin={})", taxYear, adminId, d.preparedBy());
        return detail(taxYear);
    }

    /** Throws a draft away. An approved year cannot be removed. */
    @Transactional
    public void discard(int taxYear) {
        TaxYearDetailResponse d = detail(taxYear);
        if (!"DRAFT".equals(d.status())) throw new IllegalStateException("Only a draft can be discarded.");
        clear(taxYear);
    }

    @Transactional(readOnly = true)
    public TaxYearOutlookResponse outlook(LocalDate today) {
        int current = TaxYearRules.taxYearOf(today), next = current + 1;
        boolean currentReady = rules.find(current).isPresent(), nextReady = rules.find(next).isPresent();
        return new TaxYearOutlookResponse(current, currentReady, next, nextReady, TaxYearRules.startOf(next),
                TaxYearOutlookRules.daysUntilNextStarts(today), TaxYearOutlookRules.warn(today, currentReady, nextReady));
    }

    private void clear(int taxYear) {
        jdbc.update("DELETE FROM hr_tax_tables WHERE tax_year = ?", taxYear);
        jdbc.update("DELETE FROM hr_tax_rebates WHERE tax_year = ?", taxYear);
        jdbc.update("DELETE FROM hr_statutory_tax_years WHERE tax_year = ? AND status = 'DRAFT'", taxYear);
    }

    private TaxYearDetailResponse detail(int taxYear) {
        List<TaxYearDetailResponse.Bracket> brackets = jdbc.query(
                "SELECT income_from, income_to, base_tax, marginal_rate FROM hr_tax_tables WHERE tax_year = ? ORDER BY income_from",
                (rs, i) -> new TaxYearDetailResponse.Bracket(rs.getBigDecimal(1), rs.getBigDecimal(2), rs.getBigDecimal(3), rs.getBigDecimal(4)), taxYear);
        BigDecimal[] rebate = new BigDecimal[3];
        jdbc.query("SELECT rebate_type, amount FROM hr_tax_rebates WHERE tax_year = ?", rs -> {
            switch (rs.getString(1)) { case "PRIMARY" -> rebate[0] = rs.getBigDecimal(2); case "SECONDARY" -> rebate[1] = rs.getBigDecimal(2); default -> rebate[2] = rs.getBigDecimal(2); }
        }, taxYear);
        List<TaxYearDetailResponse> rows = jdbc.query("""
                SELECT tax_year, label, effective_from, effective_to, status, uif_monthly_ceiling, uif_rate_employee, uif_rate_employer, sdl_rate, sdl_threshold,
                       retirement_cap_amount, retirement_cap_pct, travel_taxable_pct, mtc_taxpayer, mtc_first_dependant, mtc_additional,
                       source_note, prepared_by, prepared_at, approved_by, approved_at, approval_note
                FROM hr_statutory_tax_years WHERE tax_year = ?""", (rs, i) -> {
            Timestamp pa = rs.getTimestamp("prepared_at"), aa = rs.getTimestamp("approved_at");
            TaxYearDetailResponse x = new TaxYearDetailResponse(rs.getInt("tax_year"), rs.getString("label"), rs.getDate("effective_from").toLocalDate(),
                    rs.getDate("effective_to").toLocalDate(), rs.getString("status"), brackets, rebate[0], rebate[1], rebate[2],
                    rs.getBigDecimal("uif_monthly_ceiling"), rs.getBigDecimal("uif_rate_employee"), rs.getBigDecimal("uif_rate_employer"),
                    rs.getBigDecimal("sdl_rate"), rs.getBigDecimal("sdl_threshold"), rs.getBigDecimal("retirement_cap_amount"),
                    rs.getBigDecimal("retirement_cap_pct"), rs.getBigDecimal("travel_taxable_pct"), rs.getBigDecimal("mtc_taxpayer"),
                    rs.getBigDecimal("mtc_first_dependant"), rs.getBigDecimal("mtc_additional"), rs.getString("source_note"),
                    (UUID) rs.getObject("prepared_by"), pa == null ? null : pa.toInstant(), (UUID) rs.getObject("approved_by"),
                    aa == null ? null : aa.toInstant(), rs.getString("approval_note"), List.of());
            return x;
        }, taxYear);
        if (rows.isEmpty()) throw new ResourceNotFoundException("Tax year", String.valueOf(taxYear));
        TaxYearDetailResponse x = rows.get(0);
        List<String> problems = TaxYearRules.problems(draftOf(x));
        return new TaxYearDetailResponse(x.taxYear(), x.label(), x.effectiveFrom(), x.effectiveTo(), x.status(), x.brackets(), x.primaryRebate(),
                x.secondaryRebate(), x.tertiaryRebate(), x.uifMonthlyCeiling(), x.uifRateEmployee(), x.uifRateEmployer(), x.sdlRate(), x.sdlThreshold(),
                x.retirementCapAmount(), x.retirementCapPct(), x.travelTaxablePct(), x.mtcTaxpayer(), x.mtcFirstDependant(), x.mtcAdditional(),
                x.sourceNote(), x.preparedBy(), x.preparedAt(), x.approvedBy(), x.approvedAt(), x.approvalNote(), problems);
    }

    private static TaxYearRules.Draft draftOf(TaxYearDraftRequest r) {
        return new TaxYearRules.Draft(r.taxYear(), TaxYearRules.startOf(r.taxYear()), TaxYearRules.endOf(r.taxYear()), brackets(r.brackets()),
                r.primaryRebate(), r.secondaryRebate(), r.tertiaryRebate(), r.uifMonthlyCeiling(), r.uifRateEmployee(), r.uifRateEmployer(),
                r.sdlRate(), r.sdlThreshold(), r.retirementCapAmount(), r.retirementCapPct(), r.travelTaxablePct(),
                r.mtcTaxpayer(), r.mtcFirstDependant(), r.mtcAdditional(), r.sourceNote());
    }

    private static TaxYearRules.Draft draftOf(TaxYearDetailResponse x) {
        return new TaxYearRules.Draft(x.taxYear(), x.effectiveFrom(), x.effectiveTo(), brackets(x.brackets()), x.primaryRebate(), x.secondaryRebate(),
                x.tertiaryRebate(), x.uifMonthlyCeiling(), x.uifRateEmployee(), x.uifRateEmployer(), x.sdlRate(), x.sdlThreshold(),
                x.retirementCapAmount(), x.retirementCapPct(), x.travelTaxablePct(), x.mtcTaxpayer(), x.mtcFirstDependant(), x.mtcAdditional(), x.sourceNote());
    }

    private static List<TaxYearRules.Bracket> brackets(List<TaxYearDetailResponse.Bracket> b) {
        if (b == null) return List.of();
        return b.stream().map(x -> new TaxYearRules.Bracket(x.from(), x.to(), x.baseTax(), x.ratePercent())).toList();
    }
}
