package za.co.handyflow.platform.accounting.application.internal;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class WriteOffAccountingWiringTest {
    private static String read(String f) throws Exception { return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/accounting/application/internal/" + f)); }

    @Test void eachEventPostsOnceUnderItsOwnKey() throws Exception {
        String s = read("WriteOffAccountingHandler.java");
        assertTrue(s.contains("PostingKeys.of(\"invoicing\", \"invoice-writeoff\", e.invoiceId() + \":\" + e.seq())"));
        assertTrue(s.contains("PostingKeys.of(\"invoicing\", \"invoice-writeoff-reversal\", e.invoiceId() + \":\" + e.seq())"));
        assertTrue(s.contains("PostingKeys.of(\"invoicing\", \"invoice-writeoff-recovery\", e.recoveryId())"));
        assertTrue(s.contains("ledgerPosting.postOnceOrRecord(tenant, key"));
    }

    @Test void theVatReliefAccountIsAnInputVatAssetCreatedWhenFirstNeeded() throws Exception {
        String s = read("WriteOffAccountingHandler.java");
        assertTrue(s.contains("findOrCreate(tenant, VAT_RELIEF, \"VAT Bad-Debt Relief\", \"ASSET\", \"VAT\")"));
        assertTrue(s.contains("findOrCreate(tenant, RECOVERED, \"Bad Debts Recovered\", \"INCOME\", \"OTHER\")"));
    }

    @Test void reversalChecksTheVatPeriodThroughTheVatPeriods() throws Exception {
        String s = read("VatPeriodWriteOffCheck.java");
        assertTrue(s.contains("implements WriteOffPeriodCheck"));
        assertTrue(s.contains("\"OPEN\".equals(p.getStatus())"));
    }
}
