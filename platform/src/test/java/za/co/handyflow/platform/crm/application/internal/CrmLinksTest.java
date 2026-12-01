package za.co.handyflow.platform.crm.application.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CrmLinksTest {
    @Test
    void aCustomerLinkOpensTheCustomersSectionWithThatRecord() {
        UUID id = UUID.fromString("11111111-1111-1111-1111-111111111111");
        assertThat(CrmLinks.customer(id)).isEqualTo("/customers/customers?open=11111111-1111-1111-1111-111111111111");
    }

    @Test
    void aSectionLinkUsesTheRouteTheWebAppHas() {
        assertThat(CrmLinks.section("tasks")).isEqualTo("/customers/tasks");
        assertThat(CrmLinks.section("dashboard")).isEqualTo("/customers/dashboard");
    }

    @Test
    void noCrmNotificationPointsAtTheOldCrmRouteAnyMore() throws Exception {
        try (var files = Files.walk(Path.of("src/main/java/za/co/handyflow/platform/crm"))) {
            for (Path f : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                String s = Files.readString(f);
                assertThat(s.contains("actionUrl(\"/crm")).as(f.getFileName() + " still links to /crm").isFalse();
                assertThat(s.contains("\"/crm/customers/\"")).as(f.getFileName() + " still builds /crm/customers/<id>").isFalse();
            }
        }
    }

    @Test
    void theFourNotificationSitesUseTheHelper() throws Exception {
        String base = "src/main/java/za/co/handyflow/platform/crm/application/internal/";
        assertThat(Files.readString(Path.of(base + "WorkflowService.java"))).contains("CrmLinks.customer(lead.getId())");
        assertThat(Files.readString(Path.of(base + "ReportScheduleService.java"))).contains("CrmLinks.section(\"dashboard\")");
        assertThat(Files.readString(Path.of(base + "CrmTaskEscalationScheduler.java"))).contains("CrmLinks.section(\"tasks\")");
        String c = Files.readString(Path.of(base + "CustomerService.java"));
        assertThat(c.split("CrmLinks.customer\\(customer.getId\\(\\)\\)", -1).length - 1).isEqualTo(2);
    }
}
