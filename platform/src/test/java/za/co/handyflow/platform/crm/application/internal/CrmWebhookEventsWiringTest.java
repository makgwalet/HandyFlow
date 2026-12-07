package za.co.handyflow.platform.crm.application.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.crm.domain.model.WebhookEvent;

class CrmWebhookEventsWiringTest {
    private static String src(String f) throws Exception {
        return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/crm/" + f));
    }

    @Test void newEventsExistAndFitTheColumns() {
        for (String n : new String[] {"CUSTOMER_UPDATED", "CUSTOMER_DELETED", "OPPORTUNITY_CREATED", "OPPORTUNITY_LOST"}) {
            assertThat(WebhookEvent.valueOf(n).name().length() <= 30).isTrue();
        }
        int all = 0;
        for (WebhookEvent e : WebhookEvent.values()) all += e.name().length() + 1;
        assertThat(all <= 200).as("all events fit the webhook's 200-character events column").isTrue();
        assertThat(WebhookRules.parseEvents("OPPORTUNITY_LOST,CUSTOMER_DELETED").size() == 2).isTrue();
    }

    @Test void eachEventIsPublishedFromItsPlace() throws Exception {
        String c = src("application/internal/CustomerService.java");
        assertThat(c.contains("WebhookEvent.CUSTOMER_UPDATED, customer")).isTrue();
        assertThat(c.contains("WebhookEvent.CUSTOMER_DELETED, customer")).isTrue();
        String o = src("application/internal/OpportunityService.java");
        assertThat(o.contains("WebhookEvent.OPPORTUNITY_CREATED")).isTrue();
        assertThat(o.contains("WebhookEvent.OPPORTUNITY_LOST")).isTrue();
    }
}
