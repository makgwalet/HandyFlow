package za.co.handyflow.platform.pos.application.internal;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.pos.dto.ProcessSaleRequest;
import za.co.handyflow.platform.shared.BusinessException;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PosOfflinePostRulesTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private final UUID item = UUID.randomUUID();

    private String payload(String method, String items) {
        return "{\"localNumber\":\"OFF-AB1-000007\",\"paymentMethod\":\"" + method + "\",\"amountTendered\":100,\"items\":" + items + "}";
    }
    private String oneLine() { return "[{\"catalogueItemId\":\"" + item + "\",\"itemName\":\"Mug\",\"qty\":2,\"unitPrice\":49.90,\"discountPct\":0}]"; }
    private void refused(String payload, String text) {
        assertThatThrownBy(() -> PosOfflinePostRules.rebuild(mapper, payload, "sale-0001-abcd", "OFF-AB1-000007")).isInstanceOf(BusinessException.class).hasMessageContaining(text);
    }

    @Test void rebuildsACashSaleExactlyAsTheTillMadeIt() {
        ProcessSaleRequest r = PosOfflinePostRules.rebuild(mapper, payload("CASH", oneLine()), "sale-0001-abcd", "OFF-AB1-000007");
        assertThat(r.paymentMethod()).isEqualTo("CASH");
        assertThat(r.amountTendered()).isEqualByComparingTo("100");
        assertThat(r.clientTransactionId()).isEqualTo("sale-0001-abcd");
        assertThat(r.customerId()).isNull();
        assertThat(r.paymentRef()).isNull();
        assertThat(r.splitPayments()).isNull();
        assertThat(r.items()).hasSize(1);
        assertThat(r.items().get(0).catalogueItemId()).isEqualTo(item);
        assertThat(r.items().get(0).qty()).isEqualByComparingTo("2");
        assertThat(r.items().get(0).unitPrice()).isEqualByComparingTo(new BigDecimal("49.90"));
        assertThat(r.notes()).contains("OFF-AB1-000007").contains("posted by a manager");
    }

    @Test void refusesAnythingButCash() { refused(payload("CARD", oneLine()), "Only a cash sale"); }
    @Test void refusesMissingOrUnreadablePayloads() {
        refused(null, "Nothing was kept");
        refused("  ", "Nothing was kept");
        refused("{oops", "cannot be read");
        refused("[1,2]", "cannot be read");
    }
    @Test void refusesNoItems() { refused(payload("CASH", "[]"), "no items"); refused("{\"paymentMethod\":\"CASH\"}", "no items"); }
    @Test void refusesBadLines() {
        refused(payload("CASH", "[{\"catalogueItemId\":\"" + item + "\",\"qty\":0,\"unitPrice\":5}]"), "quantity");
        refused(payload("CASH", "[{\"catalogueItemId\":\"" + item + "\",\"qty\":1,\"unitPrice\":-5}]"), "price");
        refused(payload("CASH", "[{\"catalogueItemId\":\"" + item + "\",\"qty\":1,\"unitPrice\":5,\"discountPct\":101}]"), "discount");
        refused(payload("CASH", "[{\"catalogueItemId\":\"not-a-uuid\",\"qty\":1,\"unitPrice\":5}]"), "invalid item");
        refused(payload("CASH", "[{\"qty\":1,\"unitPrice\":5}]"), "no item");
        refused(payload("CASH", "[{\"catalogueItemId\":\"" + item + "\",\"qty\":\"x\",\"unitPrice\":5}]"), "quantity");
    }
    @Test void allowsACustomItemWithAName() {
        ProcessSaleRequest r = PosOfflinePostRules.rebuild(mapper, payload("CASH", "[{\"itemName\":\"Open item\",\"qty\":1,\"unitPrice\":5}]"), "sale-0001-abcd", null);
        assertThat(r.items().get(0).catalogueItemId()).isNull();
        assertThat(r.items().get(0).itemName()).isEqualTo("Open item");
    }
    @Test void aMissingTenderedAmountIsNotMadeUp() {
        ProcessSaleRequest r = PosOfflinePostRules.rebuild(mapper, "{\"paymentMethod\":\"CASH\",\"items\":" + oneLine() + "}", "sale-0001-abcd", null);
        assertThat(r.amountTendered()).isNull();
    }
}
