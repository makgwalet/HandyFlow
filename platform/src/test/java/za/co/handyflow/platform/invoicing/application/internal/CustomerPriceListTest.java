package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.invoicing.domain.model.CustomerPriceRules;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CustomerPriceListTest {
    private static final UUID A = UUID.randomUUID(), B = UUID.randomUUID(), C = UUID.randomUUID();
    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static String read(String rel) throws Exception { return Files.readString(Path.of("src/main/" + rel)); }

    @Test void theListPriceWinsWhereTheListHasOne() {
        var r = CustomerPriceRules.resolve(List.of(A, B), Map.of(A, d("80.00")), Map.of(A, d("100.00"), B, d("50.00")));
        assertEquals(d("80.00"), r.get(A).price());
        assertTrue(r.get(A).onList());
        assertEquals(d("50.00"), r.get(B).price());
        assertFalse(r.get(B).onList());
    }

    @Test void aListPriceOfZeroIsAPriceNotAGap() {
        var r = CustomerPriceRules.resolve(List.of(A), Map.of(A, d("0.00")), Map.of(A, d("100.00")));
        assertEquals(d("0.00"), r.get(A).price());
        assertTrue(r.get(A).onList());
    }

    @Test void anItemWithNoPriceAnywhereIsLeftOut() {
        var r = CustomerPriceRules.resolve(List.of(A, C), Map.of(), Map.of(A, d("10.00")));
        assertEquals(1, r.size());
        assertFalse(r.containsKey(C));
    }

    @Test void noListAtAllMeansTheNormalPrices() {
        var r = CustomerPriceRules.resolve(List.of(A), null, Map.of(A, d("10.00")));
        assertEquals(d("10.00"), r.get(A).price());
        assertFalse(r.get(A).onList());
    }

    @Test void aNegativeListPriceIsIgnored() {
        var r = CustomerPriceRules.resolve(List.of(A), Map.of(A, d("-1.00")), Map.of(A, d("10.00")));
        assertEquals(d("10.00"), r.get(A).price());
    }

    @Test void theServiceIsScopedToTheCompanyAndLimitsTheRequest() throws Exception {
        String s = read("java/za/co/handyflow/platform/invoicing/application/internal/CustomerPriceListService.java");
        assertTrue(s.contains("WHERE tenant_id = ? AND customer_id = ?"));
        assertTrue(s.contains("MAX_ITEMS = 200") && s.contains("itemIds.size() > MAX_ITEMS"));
        assertTrue(s.contains("catalogue.priceLists(tenantId)"), "only the company's own lists can be chosen");
        assertTrue(s.contains("list.defaultList()"), "choosing the default list removes the assignment");
    }

    @Test void endpointsNeedTheRightPermissions() throws Exception {
        String c = read("java/za/co/handyflow/platform/invoicing/api/CustomerPriceListController.java");
        for (String[] e : new String[][]{{"@GetMapping(\"/price-lists\")", "INVOICE_READ"}, {"@GetMapping(\"/customers/{customerId}/price-list\")", "INVOICE_READ"},
                {"@PutMapping(\"/customers/{customerId}/price-list\")", "INVOICE_SEND"}, {"@PostMapping(\"/customers/{customerId}/item-prices\")", "INVOICE_READ"}}) {
            int a = c.indexOf(e[0]);
            assertTrue(a > 0 && c.substring(a, a + 140).contains("hasAuthority('" + e[1] + "')"), e[0]);
        }
    }

    @Test void theCatalogueFacadeOffersListsAndPricesWithoutBreakingOthers() throws Exception {
        String f = read("java/za/co/handyflow/platform/catalogue/CatalogueFacade.java");
        assertTrue(f.contains("default List<PriceListSummary> priceLists(") && f.contains("default java.util.Map<UUID, java.math.BigDecimal> pricesOnList("));
        String i = read("java/za/co/handyflow/platform/catalogue/application/internal/CatalogueFacadeImpl.java");
        assertTrue(i.contains("@org.springframework.beans.factory.annotation.Autowired(required = false)") && i.contains("pricingService.pricesOnList(tenantId, priceListId"));
    }

    @Test void theMigrationKeepsOneListPerCustomer() throws Exception {
        assertTrue(read("resources/db/migration/V1001__customer_price_list.sql").contains("PRIMARY KEY (tenant_id, customer_id)"));
    }
}
