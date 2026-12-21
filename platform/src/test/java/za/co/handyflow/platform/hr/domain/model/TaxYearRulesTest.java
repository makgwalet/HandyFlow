package za.co.handyflow.platform.hr.domain.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class TaxYearRulesTest {

    private static BigDecimal d(String s) { return new BigDecimal(s); }

    private static TaxYearRules.Bracket b(String from, String to, String base, String rate) {
        return new TaxYearRules.Bracket(d(from), to == null ? null : d(to), d(base), d(rate));
    }

    /** The 2027 table as loaded by V485, used as a figure set that is known to be consistent. */
    private static List<TaxYearRules.Bracket> good() {
        return new ArrayList<>(List.of(b("0", "245100", "0", "18"), b("245100", "383100", "44118", "26"), b("383100", "530200", "79998", "31"),
                b("530200", "695800", "125599", "36"), b("695800", "887000", "185215", "39"), b("887000", "1878600", "259783", "41"),
                b("1878600", null, "666339", "45")));
    }

    private static TaxYearRules.Draft draft(int year, List<TaxYearRules.Bracket> br) {
        return new TaxYearRules.Draft(year, TaxYearRules.startOf(year), TaxYearRules.endOf(year), br, d("17820"), d("9765"), d("3249"),
                d("17712"), d("0.01"), d("0.01"), d("0.01"), d("500000"), d("430000"), d("0.275"), d("0.8"), d("376"), d("376"), d("254"),
                "SARS rates of tax for individuals, read 21 Oct 2026");
    }

    private static boolean has(List<String> problems, String part) { return problems.stream().anyMatch(p -> p.contains(part)); }

    @Test
    void theLoaded2027FiguresPass() {
        assertThat(TaxYearRules.problems(draft(2027, good()))).isEmpty();
    }

    @Test
    void labelAndDatesFollowTheYear() {
        assertThat(TaxYearRules.label(2028)).isEqualTo("2027/28");
        assertThat(TaxYearRules.label(2027)).isEqualTo("2026/27");
        assertThat(TaxYearRules.label(2100)).isEqualTo("2099/00");
        assertThat(TaxYearRules.startOf(2028)).isEqualTo(LocalDate.of(2027, 3, 1));
        assertThat(TaxYearRules.endOf(2028)).isEqualTo(LocalDate.of(2028, 2, 29));
        assertThat(TaxYearRules.endOf(2027)).isEqualTo(LocalDate.of(2027, 2, 28));
        assertThat(TaxYearRules.taxYearOf(LocalDate.of(2027, 2, 28))).isEqualTo(2027);
        assertThat(TaxYearRules.taxYearOf(LocalDate.of(2027, 3, 1))).isEqualTo(2028);
    }

    @Test
    void wrongDatesAndYearAreRefused() {
        TaxYearRules.Draft x = draft(2028, good());
        TaxYearRules.Draft badStart = new TaxYearRules.Draft(2028, LocalDate.of(2027, 4, 1), x.effectiveTo(), x.brackets(), x.primaryRebate(), x.secondaryRebate(),
                x.tertiaryRebate(), x.uifMonthlyCeiling(), x.uifRateEmployee(), x.uifRateEmployer(), x.sdlRate(), x.sdlThreshold(), x.retirementCapAmount(),
                x.retirementCapPct(), x.travelTaxablePct(), x.mtcTaxpayer(), x.mtcFirstDependant(), x.mtcAdditional(), x.sourceNote());
        assertThat(has(TaxYearRules.problems(badStart), "start on 1 March 2027")).isTrue();
        TaxYearRules.Draft badEnd = new TaxYearRules.Draft(2028, x.effectiveFrom(), LocalDate.of(2028, 2, 28), x.brackets(), x.primaryRebate(), x.secondaryRebate(),
                x.tertiaryRebate(), x.uifMonthlyCeiling(), x.uifRateEmployee(), x.uifRateEmployer(), x.sdlRate(), x.sdlThreshold(), x.retirementCapAmount(),
                x.retirementCapPct(), x.travelTaxablePct(), x.mtcTaxpayer(), x.mtcFirstDependant(), x.mtcAdditional(), x.sourceNote());
        assertThat(has(TaxYearRules.problems(badEnd), "last day of February 2028")).isTrue();
        assertThat(has(TaxYearRules.problems(draft(1999, good())), "year it ends")).isTrue();
        assertThat(has(TaxYearRules.problems(draft(2101, good())), "year it ends")).isTrue();
    }

    @Test
    void aSourceIsRequired() {
        TaxYearRules.Draft x = draft(2028, good());
        for (String note : new String[] {null, "", "   ", "SARS"}) {
            TaxYearRules.Draft y = new TaxYearRules.Draft(2028, x.effectiveFrom(), x.effectiveTo(), x.brackets(), x.primaryRebate(), x.secondaryRebate(),
                    x.tertiaryRebate(), x.uifMonthlyCeiling(), x.uifRateEmployee(), x.uifRateEmployer(), x.sdlRate(), x.sdlThreshold(), x.retirementCapAmount(),
                    x.retirementCapPct(), x.travelTaxablePct(), x.mtcTaxpayer(), x.mtcFirstDependant(), x.mtcAdditional(), note);
            assertThat(has(TaxYearRules.problems(y), "Say where the figures came from")).as("note=" + note).isTrue();
        }
    }

    @Test
    void bracketMistakesAreCaught() {
        assertThat(has(TaxYearRules.problems(draft(2028, List.of())), "Enter the tax brackets")).isTrue();

        List<TaxYearRules.Bracket> gap = good(); gap.set(1, b("245100", "383000", "44118", "26"));
        assertThat(has(TaxYearRules.problems(draft(2028, gap)), "ends at 383000 but bracket 3 starts at 383100")).isTrue();

        List<TaxYearRules.Bracket> start = good(); start.set(0, b("100", "245100", "0", "18"));
        assertThat(has(TaxYearRules.problems(draft(2028, start)), "must start at 0")).isTrue();

        List<TaxYearRules.Bracket> closed = good(); closed.set(6, b("1878600", "9999999", "666339", "45"));
        assertThat(has(TaxYearRules.problems(draft(2028, closed)), "last bracket must have no upper limit")).isTrue();

        List<TaxYearRules.Bracket> open = good(); open.set(2, b("383100", null, "79998", "31"));
        assertThat(has(TaxYearRules.problems(draft(2028, open)), "Only the last bracket")).isTrue();

        List<TaxYearRules.Bracket> flat = good(); flat.set(2, b("383100", "530200", "79998", "26"));
        assertThat(has(TaxYearRules.problems(draft(2028, flat)), "Rates must rise")).isTrue();

        List<TaxYearRules.Bracket> percent = good(); percent.set(0, b("0", "245100", "0", "0.18"));
        // 0.18 is a valid number; the check that catches a fraction typed as a percentage is the base tax of the next line
        assertThat(has(TaxYearRules.problems(draft(2028, percent)), "Bracket 2 base tax is 44118 but")).isTrue();

        List<TaxYearRules.Bracket> over = good(); over.set(6, b("1878600", null, "666339", "145"));
        assertThat(has(TaxYearRules.problems(draft(2028, over)), "between 0 and 100")).isTrue();

        List<TaxYearRules.Bracket> firstBase = good(); firstBase.set(0, b("0", "245100", "5", "18"));
        assertThat(has(TaxYearRules.problems(draft(2028, firstBase)), "first bracket's base tax must be 0")).isTrue();
    }

    @Test
    void aBaseTaxThatDoesNotFollowFromTheLineBelowIsCaughtButRoundingIsAllowed() {
        List<TaxYearRules.Bracket> typo = good(); typo.set(2, b("383100", "530200", "79899", "31"));
        assertThat(has(TaxYearRules.problems(draft(2028, typo)), "Bracket 3 base tax is 79899 but the bracket above it gives 79998")).isTrue();

        List<TaxYearRules.Bracket> rounded = good(); rounded.set(2, b("383100", "530200", "79997", "31"));
        assertThat(TaxYearRules.problems(draft(2028, rounded))).isEmpty();
        List<TaxYearRules.Bracket> tooFar = good(); tooFar.set(2, b("383100", "530200", "79996.5", "31"));
        assertThat(has(TaxYearRules.problems(draft(2028, tooFar)), "base tax")).isTrue();
    }

    @Test
    void rebatesMustBeInOrder() {
        TaxYearRules.Draft x = draft(2028, good());
        TaxYearRules.Draft swapped = new TaxYearRules.Draft(2028, x.effectiveFrom(), x.effectiveTo(), x.brackets(), d("9765"), d("17820"), d("3249"),
                x.uifMonthlyCeiling(), x.uifRateEmployee(), x.uifRateEmployer(), x.sdlRate(), x.sdlThreshold(), x.retirementCapAmount(),
                x.retirementCapPct(), x.travelTaxablePct(), x.mtcTaxpayer(), x.mtcFirstDependant(), x.mtcAdditional(), x.sourceNote());
        assertThat(has(TaxYearRules.problems(swapped), "primary rebate must be more than the secondary")).isTrue();
        TaxYearRules.Draft lowTertiary = new TaxYearRules.Draft(2028, x.effectiveFrom(), x.effectiveTo(), x.brackets(), d("17820"), d("3000"), d("3249"),
                x.uifMonthlyCeiling(), x.uifRateEmployee(), x.uifRateEmployer(), x.sdlRate(), x.sdlThreshold(), x.retirementCapAmount(),
                x.retirementCapPct(), x.travelTaxablePct(), x.mtcTaxpayer(), x.mtcFirstDependant(), x.mtcAdditional(), x.sourceNote());
        assertThat(has(TaxYearRules.problems(lowTertiary), "secondary more than the tertiary")).isTrue();
        TaxYearRules.Draft missing = new TaxYearRules.Draft(2028, x.effectiveFrom(), x.effectiveTo(), x.brackets(), null, d("9765"), d("3249"),
                x.uifMonthlyCeiling(), x.uifRateEmployee(), x.uifRateEmployer(), x.sdlRate(), x.sdlThreshold(), x.retirementCapAmount(),
                x.retirementCapPct(), x.travelTaxablePct(), x.mtcTaxpayer(), x.mtcFirstDependant(), x.mtcAdditional(), x.sourceNote());
        assertThat(has(TaxYearRules.problems(missing), "Enter the primary, secondary and tertiary rebates")).isTrue();
    }

    @Test
    void ratesAreFractionsNotPercentages() {
        TaxYearRules.Draft x = draft(2028, good());
        TaxYearRules.Draft y = new TaxYearRules.Draft(2028, x.effectiveFrom(), x.effectiveTo(), x.brackets(), x.primaryRebate(), x.secondaryRebate(),
                x.tertiaryRebate(), d("0"), d("1"), d("1"), d("1"), d("-1"), d("0"), d("27.5"), d("80"), d("0"), d("376"), d("254"), x.sourceNote());
        List<String> p = TaxYearRules.problems(y);
        assertThat(has(p, "UIF monthly ceiling")).isTrue();
        assertThat(has(p, "employee UIF rate")).isTrue();
        assertThat(has(p, "employer UIF rate")).isTrue();
        assertThat(has(p, "SDL rate")).isTrue();
        assertThat(has(p, "SDL threshold")).isTrue();
        assertThat(has(p, "retirement deduction cap amount")).isTrue();
        assertThat(has(p, "retirement deduction cap percentage")).isTrue();
        assertThat(has(p, "taxable share of a travel allowance")).isTrue();
        assertThat(has(p, "medical tax credit")).isTrue();
    }

    @Test
    void aSecondPersonMustApprove() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        assertThat(TaxYearRules.approvalProblem(a, b, "Checked every figure against the SARS pages")).isNull();
        assertThat(TaxYearRules.approvalProblem(a, a, "Checked")).contains("second person");
        assertThat(TaxYearRules.approvalProblem(a, null, "Checked")).contains("could not be identified");
        assertThat(TaxYearRules.approvalProblem(null, b, "Checked")).contains("Nobody is recorded");
        assertThat(TaxYearRules.approvalProblem(a, b, " ")).contains("what you checked");
        assertThat(TaxYearRules.approvalProblem(a, b, null)).contains("what you checked");
    }
}
