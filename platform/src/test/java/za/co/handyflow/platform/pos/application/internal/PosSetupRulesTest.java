package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class PosSetupRulesTest {

    private static PosSetupRules.Flags flags(boolean on) {
        return new PosSetupRules.Flags(on, new BigDecimal("10"), on, new BigDecimal("500"), on, on, on, on, on, on, on, "1010", "4000", "2100");
    }

    @Test
    void theSafeProfileHasNothingToFix() {
        assertThat(PosSetupRules.blockers(PosSetupRules.checklist(flags(true)))).isEmpty();
        assertThat(PosSetupRules.confirmProblem(PosSetupRules.checklist(flags(true)))).isNull();
    }

    @Test
    void everyControlSwitchedOffBlocksTheFirstSale() {
        List<String> b = PosSetupRules.blockers(PosSetupRules.checklist(flags(false)));
        assertThat(b).hasSize(7);
        assertThat(PosSetupRules.confirmProblem(PosSetupRules.checklist(flags(false)))).startsWith("Setup cannot be confirmed yet.");
    }

    @Test
    void adviceItemsNeverBlock() {
        PosSetupRules.Flags f = new PosSetupRules.Flags(true, BigDecimal.TEN, true, BigDecimal.TEN, true, true, true, true, true, false, false, "", "4000", "2100");
        assertThat(PosSetupRules.blockers(PosSetupRules.checklist(f))).isEmpty();
        assertThat(PosSetupRules.checklist(f)).filteredOn(i -> !i.ok()).extracting(PosSetupRules.Item::key)
                .containsExactlyInAnyOrder("useCompanyVat", "invoiceAccountSales", "glCodes");
    }

    @Test
    void oneWrongControlIsNamed() {
        PosSetupRules.Flags f = new PosSetupRules.Flags(true, BigDecimal.TEN, false, BigDecimal.ZERO, true, true, true, true, true, true, true, "1010", "4000", "2100");
        assertThat(PosSetupRules.blockers(PosSetupRules.checklist(f))).containsExactly("Refunds above a limit need a manager");
    }

    @Test
    void diffListsOnlyWhatChangedAndComparesNumbersByValue() {
        Map<String, String> before = new LinkedHashMap<>();
        before.put("enforcePriceControl", "false");
        before.put("maxRefundWithoutManager", "20.0");
        before.put("glCashAccountCode", "1010");
        Map<String, String> after = new LinkedHashMap<>();
        after.put("enforcePriceControl", "true");
        after.put("maxRefundWithoutManager", "20.00");
        after.put("glCashAccountCode", "1011");
        assertThat(PosSetupRules.diff(before, after)).containsExactly(
                new PosSetupRules.Change("enforcePriceControl", "false", "true"),
                new PosSetupRules.Change("glCashAccountCode", "1010", "1011"));
    }

    @Test
    void nothingChangedMeansNoHistory() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("a", "1");
        assertThat(PosSetupRules.diff(m, new LinkedHashMap<>(m))).isEmpty();
    }

    @Test
    void aSettingThatWasNullAndNowHasAValueIsAChange() {
        Map<String, String> before = new LinkedHashMap<>();
        before.put("autoRetryMaxAttempts", null);
        Map<String, String> after = new LinkedHashMap<>();
        after.put("autoRetryMaxAttempts", "3");
        assertThat(PosSetupRules.diff(before, after)).hasSize(1);
    }
}
