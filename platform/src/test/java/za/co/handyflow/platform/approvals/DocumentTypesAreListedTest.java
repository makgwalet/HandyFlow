package za.co.handyflow.platform.approvals;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Settings shows which documents are approved without anybody looking (AutomaticApprovals.TYPES). A module that starts to ask the engine for a new kind of document must be on that list.
 * If this fails: add the document to TYPES and the call here.
 */
class DocumentTypesAreListedTest {

    /** The classes that ask the engine which rule applies, and how often they do. */
    private static final Map<String, Integer> KNOWN = new TreeMap<>(Map.of("ApService", 1, "ApCreditNoteService", 1, "ExpensesService", 2, "CreditNoteService", 1, "ChangeOrderService", 2,
            "RequisitionService", 2, "ScmService", 2, "PoAmendmentService", 2, "FuelRequisitionService", 1));
    static { KNOWN.putAll(Map.of("FuelPurchasingService", 1, "FuelPricingService", 1, "FuelService", 1)); }

    @Test @DisplayName("every call of ApprovalFacade.submit is known")
    void everyCallIsKnown() throws IOException {
        var call = Pattern.compile("\\bapproval\\w*\\.submit\\(");
        Map<String, Integer> found = new TreeMap<>();
        try (var files = Files.walk(Path.of("src/main/java/za/co/handyflow/platform"))) {
            for (Path f : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                String s = Files.readString(f);
                if (!s.contains("approvals.application.ApprovalFacade")) continue;
                int n = (int) call.matcher(s.replaceAll("(?m)^\\s*(\\*|//).*$", "")).results().count();
                if (n > 0) found.put(f.getFileName().toString().replace(".java", ""), n);
            }
        }
        assertEquals(KNOWN, found);
    }
}
