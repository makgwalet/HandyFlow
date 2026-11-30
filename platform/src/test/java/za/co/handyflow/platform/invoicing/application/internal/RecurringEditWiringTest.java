package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Source scan: every recurring edit finds the schedule within the company, refuses a cancelled one, and the endpoints are protected. */
class RecurringEditWiringTest {
    private static String read(String rel) throws Exception {
        return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/invoicing/" + rel));
    }

    private static String method(String src, String name) {
        int a = src.indexOf("public RecurringScheduleResponse " + name + "(");
        assertTrue(a > 0, name);
        int b = src.indexOf("\n    }\n", a);
        return src.substring(a, b);
    }

    @Test void everyEditFindsTheScheduleByCompanyAndRefusesACancelledOne() throws Exception {
        String s = read("application/internal/RecurringScheduleService.java");
        for (String m : new String[]{"updateSchedule", "updateLineItem", "removeLineItem"}) {
            String body = method(s, m);
            assertTrue(body.contains("findActive(tenantId,"), m);
            assertTrue(body.contains("RecurringEditRules.statusProblem("), m);
            assertTrue(body.contains("scheduleRepo.save(schedule)"), m);
        }
    }

    @Test void lineEditsRefuseHourlyContractsAndTheLastLineIsKept() throws Exception {
        String s = read("application/internal/RecurringScheduleService.java");
        assertTrue(method(s, "updateLineItem").contains("lineEditProblem(schedule.isVariableHours())"));
        assertTrue(method(s, "removeLineItem").contains("removeProblem(schedule.getLineItems().size())"));
    }

    @Test void aChangedLineGetsTheVatTheCompanysStatusCallsFor() throws Exception {
        assertTrue(method(read("application/internal/RecurringScheduleService.java"), "updateLineItem").contains("lineVatRate(tenantId, req)"));
    }

    @Test void theEndpointsNeedInvoiceCreate() throws Exception {
        String c = read("api/RecurringScheduleController.java");
        for (String path : new String[]{"@PutMapping(\"/recurring-schedules/{id}\")", "@PutMapping(\"/recurring-schedules/{id}/line-items/{lineId}\")",
                "@DeleteMapping(\"/recurring-schedules/{id}/line-items/{lineId}\")"}) {
            int a = c.indexOf(path);
            assertTrue(a > 0, path);
            assertTrue(c.substring(a, a + 120).contains("hasAuthority('INVOICE_CREATE')"), path);
        }
    }
}
