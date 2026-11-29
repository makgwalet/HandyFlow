package za.co.handyflow.platform.accounting;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Source checks: only profit-and-loss accounts reset at the financial year start, and balance-sheet accounts never do. */
class GeneralLedgerYearWiringTest {
    private static String svc() throws Exception {
        return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/accounting/application/internal/GeneralLedgerService.java"));
    }

    @Test void profitAndLossBringsForwardFromTheYearStartAndBalanceSheetFromTheBeginning() throws Exception {
        String s = svc();
        assertTrue(s.contains("profitAndLoss ? yearStart : LedgerAggregates.BEGINNING"));
        assertTrue(s.contains("FinancialYearRules.startOf(from, startMonth)"));
    }

    @Test void onlyProfitAndLossGetsYearEndTransfers() throws Exception {
        assertTrue(svc().contains("profitAndLoss ? LedgerReportRules.yearEndsWithin(from, to, startMonth) : List.of()"));
    }

    @Test void theCompanysOwnYearStartMonthIsUsed() throws Exception {
        assertTrue(svc().contains("settings.financialYearStartMonth(tenantId)"));
    }
}
