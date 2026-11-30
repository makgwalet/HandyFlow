package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.catalogue.CatalogueFacade;
import za.co.handyflow.platform.catalogue.CatalogueItemSummary;
import za.co.handyflow.platform.catalogue.SaleTerms;
import za.co.handyflow.platform.invoicing.dto.AddLineItemRequest;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CatalogueSaleTest {

    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @Test void onlyAnActiveItemMayBeSold() {
        assertNull(CatalogueSaleRules.problem("Cement", "ACTIVE", null, d("10"), null, false));
        for (String st : List.of("DRAFT", "SUSPENDED", "DISCONTINUED", "ARCHIVED")) {
            String p = CatalogueSaleRules.problem("Cement", st, null, d("10"), null, false);
            assertNotNull(p, st);
            assertTrue(p.contains("'Cement'") && p.contains(st.toLowerCase()), p);
        }
    }

    @Test void priceUnderTheMinimumIsRefusedWithoutSayingWhatTheMinimumIs() {
        String p = CatalogueSaleRules.problem("Cement", "ACTIVE", d("80.00"), d("79.99"), null, false);
        assertNotNull(p);
        assertFalse(p.contains("80"), p);
        assertNull(CatalogueSaleRules.problem("Cement", "ACTIVE", d("80.00"), d("80.00"), null, false));
        assertNull(CatalogueSaleRules.problem("Cement", "ACTIVE", null, d("1.00"), null, false));
    }

    @Test void theLineDiscountCountsTowardsTheMinimum() {
        assertNull(CatalogueSaleRules.problem("Cement", "ACTIVE", d("90.00"), d("100.00"), d("10"), false));
        assertNotNull(CatalogueSaleRules.problem("Cement", "ACTIVE", d("90.00"), d("100.00"), d("10.01"), false));
    }

    @Test void aForeignCurrencyPriceIsNotComparedButTheStatusStillIs() {
        assertNull(CatalogueSaleRules.problem("Cement", "ACTIVE", d("900.00"), d("5.00"), null, true));
        assertNotNull(CatalogueSaleRules.problem("Cement", "SUSPENDED", d("900.00"), d("5.00"), null, true));
    }

    private static CatalogueFacade facade(Map<UUID, SaleTerms> terms) {
        return new CatalogueFacade() {
            public List<CatalogueItemSummary> searchItems(TenantId t, String q) { return List.of(); }
            public Optional<CatalogueItemSummary> findItemById(TenantId t, UUID id) { return Optional.empty(); }
            public Optional<CatalogueItemSummary> findItemByBarcode(TenantId t, String b) { return Optional.empty(); }
            @Override public Optional<SaleTerms> saleTerms(TenantId t, UUID id) { return Optional.ofNullable(terms.get(id)); }
        };
    }

    private static AddLineItemRequest line(UUID item, String price) {
        return new AddLineItemRequest(item, "Line", "each", d("1"), d(price), null);
    }

    @Test void theCheckLooksAtCatalogueLinesOnly() {
        UUID ok = UUID.randomUUID(), off = UUID.randomUUID(), cheap = UUID.randomUUID();
        var check = new CatalogueSaleCheck(facade(Map.of(
                ok, new SaleTerms("Cement", "ACTIVE", d("50")),
                off, new SaleTerms("Paint", "DISCONTINUED", null),
                cheap, new SaleTerms("Brick", "ACTIVE", d("5")))));
        TenantId t = TenantId.generate();
        assertNull(check.problem(t, List.of(line(ok, "60"), line(null, "1")), false));
        assertTrue(check.problem(t, List.of(line(ok, "60"), line(off, "10")), false).contains("Paint"));
        assertTrue(check.problem(t, List.of(line(cheap, "4")), false).contains("Brick"));
        assertNull(check.problem(t, List.of(line(UUID.randomUUID(), "1")), false), "an unknown item is left to the document's own checks");
        assertNull(check.problem(t, null, false));
    }

    private static String src(String p) throws Exception {
        return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/" + p));
    }

    @Test void theDocumentServicesCallTheCheck() throws Exception {
        for (String f : List.of("invoicing/application/internal/InvoiceComposeService.java", "invoicing/application/internal/QuoteComposeService.java")) {
            String s = src(f);
            assertTrue(s.contains("private CatalogueSaleCheck saleCheck;"), f);
            assertTrue(s.contains("saleCheck.problem(tenantId, req.lines()"), f);
        }
        String q = src("invoicing/application/internal/QuoteService.java");
        assertTrue(q.contains("saleCheck.problem(tenantId, java.util.List.of(request), false)"));
        String rep = src("supplychain/application/internal/ReplenishmentService.java");
        assertTrue(rep.contains("ci.deleted_at IS NULL AND ci.status NOT IN ('DISCONTINUED', 'ARCHIVED')"), "reordering skips discontinued and deleted items");
        assertTrue(src("catalogue/CatalogueFacade.java").contains("default Optional<SaleTerms> saleTerms("));
        assertTrue(src("catalogue/application/internal/CatalogueFacadeImpl.java").contains("public Optional<za.co.handyflow.platform.catalogue.SaleTerms> saleTerms("));
    }
}
