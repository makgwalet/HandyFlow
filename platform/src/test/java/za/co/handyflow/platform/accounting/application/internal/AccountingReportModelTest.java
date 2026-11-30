package za.co.handyflow.platform.accounting.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.accounting.dto.AgingReportResponse;
import za.co.handyflow.platform.accounting.dto.FinancialReportResponse;
import za.co.handyflow.platform.accounting.dto.FinancialReportResponse.ReportLine;
import za.co.handyflow.platform.accounting.dto.FinancialReportResponse.ReportSection;
import za.co.handyflow.platform.accounting.dto.Vat201Response;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

class AccountingReportModelTest {

    private static final LocalDate FROM = LocalDate.of(2026, 1, 1), TO = LocalDate.of(2026, 1, 31), TODAY = LocalDate.of(2026, 2, 3);
    private static BigDecimal d(String v) { return new BigDecimal(v); }

    private static FinancialReportResponse report(String type, BigDecimal net) {
        return new FinancialReportResponse(type, FROM, TO,
                List.of(new ReportSection("Income", List.of(new ReportLine("4000", "Sales", d("1000.00")), new ReportLine("4100", "Refunds", d("-50.00"))), d("950.00"))), net);
    }

    @Test void aProfitAndLossShowsItsNetResultAsAPositiveAmountUnderTheRightLabel() {
        var profit = AccountingReportModel.financial(report("PROFIT_AND_LOSS", d("950.00")), "Acme", "4000000000", FROM, TO, TODAY);
        assertEquals("PROFIT & LOSS", profit.title());
        assertEquals("NET PROFIT", profit.netLabel());
        assertEquals("pos", profit.netTone());
        assertEquals("teal", profit.accent());
        var loss = AccountingReportModel.financial(report("PROFIT_AND_LOSS", d("-120.50")), "Acme", null, FROM, TO, TODAY);
        assertEquals("NET LOSS", loss.netLabel());
        assertEquals("neg", loss.netTone());
        assertFalse(loss.netText().contains("−"), "a loss is a labelled positive amount");
        assertFalse(loss.hasVatReg());
    }

    @Test void negativeLinesKeepTheirSign() {
        var m = AccountingReportModel.financial(report("PROFIT_AND_LOSS", d("950.00")), "Acme", "4000000000", FROM, TO, TODAY);
        assertTrue(m.sections().get(0).lines().get(1).amount().startsWith("−"), m.sections().get(0).lines().get(1).amount());
        assertEquals("INCOME", m.sections().get(0).title());
        assertEquals("Total Income", m.sections().get(0).totalLabel());
        assertTrue(m.hasVatReg());
        assertEquals("1 January 2026 – 31 January 2026", m.metaText());
    }

    @Test void aBalanceSheetShowsItsNetPositionWithItsSign() {
        var m = AccountingReportModel.financial(report("BALANCE_SHEET", d("-10.00")), "Acme", null, FROM, TO, TODAY);
        assertEquals("BALANCE SHEET", m.title());
        assertEquals("navy", m.accent());
        assertEquals("NET POSITION", m.netLabel());
        assertTrue(m.netText().startsWith("−"));
    }

    @Test void theTrialBalanceTotalsItsColumnsAndLeavesEmptySidesBlank() {
        var r = new FinancialReportResponse("TRIAL_BALANCE", FROM, TO, List.of(new ReportSection("All", List.of(
                new ReportLine("1000", "Bank", d("0"), d("300.00"), d("0")),
                new ReportLine("3000", "Capital", d("0"), d("0"), d("100.00")),
                new ReportLine("4000", "Sales", d("0"), null, d("200.00"))), d("0"))), d("0"));
        var m = AccountingReportModel.trialBalance(r, "Acme", FROM, TO, TODAY);
        assertTrue(m.isTrial());
        assertEquals(3, m.trialRows().size());
        assertEquals("", m.trialRows().get(0).credit());
        assertEquals("", m.trialRows().get(2).debit());
        assertEquals(m.trialDebit(), m.trialCredit());
        assertEquals("amber", m.accent());
    }

    @Test void anEmptyTrialBalanceStillHasTotals() {
        var m = AccountingReportModel.trialBalance(new FinancialReportResponse("TRIAL_BALANCE", FROM, TO, List.of(), d("0")), "Acme", FROM, TO, TODAY);
        assertFalse(m.hasTrialRows());
        assertNotNull(m.trialDebit());
    }

    @Test void vat201ExplainsWhichWayTheNetAmountGoes() {
        var pay = AccountingReportModel.vat201(new Vat201Response(FROM, TO, 12, d("1000"), d("150"), d("40"), d("110")), "Acme", "4000000000", TODAY);
        assertEquals(4, pay.vatBoxes().size());
        assertEquals("12 invoices", pay.vatBoxes().get(0).desc());
        assertEquals("Payable to SARS", pay.vatBoxes().get(3).desc());
        var refund = AccountingReportModel.vat201(new Vat201Response(FROM, TO, 1, d("100"), d("15"), d("40"), d("-25")), "Acme", null, TODAY);
        assertEquals("Refund due from SARS", refund.vatBoxes().get(3).desc());
        assertFalse(refund.vatBoxes().get(3).value().contains("−"));
        assertTrue(pay.disclaimer().contains("verify figures with your accountant"));
        assertEquals("1 January 2026 to 31 January 2026", pay.metaText());
    }

    @Test void theAgeingReportNamesWalkInClientsAndTotalsOutstanding() {
        var a = new AgingReportResponse(TODAY, List.of(
                new AgingReportResponse.AgingLine(UUID.randomUUID(), "INV-1", null, null, 0, d("100"), "CURRENT"),
                new AgingReportResponse.AgingLine(UUID.randomUUID(), "INV-2", "Bob", LocalDate.of(2025, 12, 1), 63, d("200"), "61-90")),
                d("100"), d("0"), d("0"), d("200"), d("0"), d("300"));
        var m = AccountingReportModel.arAging(a, "Acme", TODAY);
        assertEquals(5, m.buckets().size());
        assertEquals("Walk-in client", m.agingRows().get(0).customer());
        assertEquals("—", m.agingRows().get(0).days());
        assertEquals("63", m.agingRows().get(1).days());
        assertEquals("TOTAL OUTSTANDING AR", m.totalLabel());
        assertEquals("neg", m.totalTone());
        assertEquals("red", m.accent());
    }

    @Test void theFooterNamesTheCompanyAndTheDay() {
        assertEquals("Generated by HandyFlow Business Operating System • Acme • 3 February 2026", AccountingReportModel.footer("Acme", TODAY));
    }

    // ---- the template can only call what the model offers ----

    private static boolean has(Class<?> c, String name) {
        return Arrays.stream(c.getMethods()).anyMatch(m -> m.getName().equals(name) && m.getParameterCount() == 0);
    }

    @Test void everyAccessorTheTemplateUsesExists() throws IOException {
        String html = Files.readString(Path.of("src/main/resources/documents/accounting-report.html"));
        assertTrue(html.contains("documents/fragments :: styles"));
        assertTrue(html.contains("brand.css()"));
        assertFalse(html.contains("th:utext=\"${doc"));
        Matcher doc = Pattern.compile("\\bdoc\\.(\\w+)\\(\\)").matcher(html);
        while (doc.find()) assertTrue(has(AccountingReportModel.class, doc.group(1)), "doc." + doc.group(1) + "()");
        Object[][] loops = {{"s", AccountingReportModel.Section.class}, {"l", AccountingReportModel.Line.class}, {"r", AccountingReportModel.TrialRow.class},
                {"b", AccountingReportModel.VatBox.class}, {"a", AccountingReportModel.AgingRow.class}};
        for (Object[] v : loops) {
            Matcher use = Pattern.compile("\\b" + v[0] + "\\.(\\w+)\\(\\)").matcher(html);
            while (use.find()) {
                String n = use.group(1);
                boolean ok = has((Class<?>) v[1], n) || (v[0].equals("b") && has(AccountingReportModel.Bucket.class, n));
                assertTrue(ok, v[0] + "." + n + "()");
            }
        }
        Matcher brand = Pattern.compile("\\bbrand\\.(\\w+)\\(\\)").matcher(html);
        while (brand.find()) assertTrue(has(za.co.handyflow.platform.shared.document.DocumentBranding.class, brand.group(1)));
    }

    @Test void theReportServiceNoLongerUsesIText() throws IOException {
        String src = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/accounting/application/internal/AccountingReportPdfService.java"));
        assertFalse(src.contains("com.itextpdf"));
        assertTrue(src.contains("renderer.pdf(\"accounting-report\""));
    }
}
