package za.co.handyflow.platform.vat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Fails when a module works out the VAT of its own invoices. The company's setting decides it, through {@code shared.InvoiceVat} or, for invoices that Invoicing makes, through the
 * Invoicing facade. Reads the source, so it needs no database.
 */
class VatIsDecidedInOnePlaceTest {

    private static final Path MAIN = Path.of("src/main/java/za/co/handyflow/platform");

    /** Who may ask for the platform's rate, and why. Everything else asks for the company's. A folder ends with a slash. */
    private static final Map<String, String> PLATFORM_RATE = Map.ofEntries(
            Map.entry("shared/", "the rate itself, and InvoiceVat for companies that are not switched over"),
            Map.entry("invoicing/", "keeps the company's setting and falls back on the platform's rate"),
            Map.entry("supplychain/", "VAT that suppliers charge"),
            Map.entry("pos/", "a till that does not follow the company's setting yet: its own switch, useCompanyVat"),
            Map.entry("catalogue/", "the standard rate proposed for a new item"),
            Map.entry("accounting/application/internal/VatReturnService.java", "the VAT return"),
            Map.entry("billing/invoicing/BillingStateReader.java", "HandyFlow's own invoices"),
            Map.entry("complianceservices/", "prices of tenders and quotes; the invoices are made by Invoicing"),
            Map.entry("compliancetender/", "prices of tenders"));

    /** Tables of invoices whose VAT is not worked out with InvoiceVat, and why. */
    private static final Map<String, String> OTHER_WAY = Map.of(
            "invoices", "Invoicing: the setting itself, line by line",
            "acc_fee_notes", "Accountant: a tick can leave VAT out, never add it for a company that is not registered (InvoiceVat.tickedRate)",
            "sc_supplier_invoices", "the supplier's VAT",
            "fuel_supplier_invoices", "the supplier's VAT",
            "facility_vendor_invoices", "the supplier's VAT");

    /** VAT made up on the spot: a fixed zero, a fixed rate, or a multiplication by a rate. */
    private static final List<Pattern> MADE_UP = List.of(
            Pattern.compile("(?<!private BigDecimal )\\b(vat|\\w*Vat|vatAmount|vatTotal)\\s*=\\s*(java\\.math\\.)?BigDecimal\\.ZERO\\s*;"),
            Pattern.compile("subtotal,\\s*(java\\.math\\.)?BigDecimal\\.ZERO\\s*\\)"),
            Pattern.compile("new (java\\.math\\.)?BigDecimal\\(\"(0\\.15|1\\.15)\"\\)"),
            Pattern.compile("\\.multiply\\([^;]*([vV]atRate|rateFraction)"));

    @Test @DisplayName("Only the named places ask for the platform's VAT rate")
    void platformRate() throws IOException {
        List<String> wrong = new ArrayList<>();
        for (var f : sources().entrySet()) {
            if (code(f.getValue()).contains("VatRateProvider") && PLATFORM_RATE.keySet().stream().noneMatch(k -> k.endsWith("/") ? f.getKey().startsWith(k) : f.getKey().equals(k))) wrong.add(f.getKey());
        }
        assertEquals(List.of(), wrong, "Ask InvoiceVat, or the Invoicing facade, for the company's VAT");
    }

    @Test @DisplayName("Every invoice a module makes for a company takes its VAT from InvoiceVat, and no module makes VAT up")
    void invoices() throws IOException {
        Map<String, String> all = sources();
        Pattern table = Pattern.compile("@Table\\(\\s*name\\s*=\\s*\"(\\w*(?:invoices|fee_notes))\"");
        List<String> wrong = new ArrayList<>(), billers = new ArrayList<>();
        for (var f : all.entrySet()) {
            Matcher t = table.matcher(f.getValue());
            if (!t.find() || !f.getValue().contains("\"tenant_id\"") || !f.getValue().contains("vat_") || OTHER_WAY.containsKey(t.group(1))) continue;
            String module = f.getKey().split("/")[0];
            billers.add(module);
            if (!f.getValue().contains("recordVat(InvoiceVat.Result")) wrong.add(t.group(1) + " does not keep its VAT type");
            for (var g : all.entrySet()) {
                if (!g.getKey().startsWith(module + "/application/")) continue;
                String entity = Path.of(f.getKey()).getFileName().toString().replace(".java", ""), java = code(g.getValue());
                if (java.contains(entity + ".create") && !java.contains("InvoiceVat")) wrong.add(g.getKey() + " makes " + t.group(1) + " without InvoiceVat");
            }
        }
        assertTrue(billers.size() >= 10, "invoices found in: " + billers);
        for (var f : all.entrySet()) {
            if (!billers.contains(f.getKey().split("/")[0])) continue;
            String java = code(f.getValue());
            for (Pattern p : MADE_UP) for (Matcher m = p.matcher(java); m.find(); ) if (!allowed(f.getKey())) wrong.add(f.getKey() + ": " + m.group());
        }
        assertEquals(List.of(), wrong);
    }

    /** The arithmetic of older invoices that know no company setting, and credit notes, which follow the VAT of the invoice they credit. */
    private static boolean allowed(String file) {
        return List.of("legalpractice/domain/model/LpInvoice.java", "facilitiesmanagement/application/internal/FmBillingSettings.java",
                "bookingagency/domain/model/CreditRules.java", "facilitiesmanagement/domain/model/FmCreditNote.java").contains(file);
    }

    @Test @DisplayName("Each way of making VAT up is found")
    void examples() {
        for (String bad : List.of("BigDecimal vatAmount = BigDecimal.ZERO;", "create(tenantId, subtotal, BigDecimal.ZERO)", "x = net.multiply(new BigDecimal(\"0.15\"))", "subtotal.multiply(rates.rateFraction())", "vat = BigDecimal.ZERO;"))
            assertTrue(MADE_UP.stream().anyMatch(p -> p.matcher(bad).find()), bad);
        for (String good : List.of("private BigDecimal amountPaid = BigDecimal.ZERO;", "boolean hasVat = vat.compareTo(BigDecimal.ZERO) > 0;", "create(tenantId, subtotal, tax.vat())"))
            assertTrue(MADE_UP.stream().noneMatch(p -> p.matcher(good).find()), good);
    }

    private static Map<String, String> sources() throws IOException {
        Map<String, String> out = new TreeMap<>();
        try (Stream<Path> files = Files.walk(MAIN)) {
            for (Path p : files.filter(f -> f.toString().endsWith(".java")).toList()) out.put(MAIN.relativize(p).toString().replace('\\', '/'), Files.readString(p));
        }
        assertTrue(out.size() > 3_000, "files read: " + out.size());
        return out;
    }

    private static String code(String java) { return java.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)//.*$", ""); }
}
