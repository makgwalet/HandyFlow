package za.co.handyflow.platform.crm.application.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.crm.domain.model.AuditAction;
import za.co.handyflow.platform.crm.domain.model.AuditEntity;

class AuditCsvRulesTest {

    @Test void headerHasSixColumns() {
        assertThat(AuditCsvRules.header()).isEqualTo("When,Who,What,Record,Action,Detail\r\n");
    }

    @Test void aLineShowsSouthAfricanTimeAndReadableWords() {
        // 08:05 UTC is 10:05 in South Africa
        String l = AuditCsvRules.line(new AuditCsvRules.Row(Instant.parse("2026-11-30T08:05:00Z"), "Sipho Dlamini", AuditEntity.CUSTOM_FIELD, "Region", AuditAction.STAGE_CHANGED, "Moved on"));
        assertThat(l).isEqualTo("2026-11-30 10:05,Sipho Dlamini,Custom field,Region,Stage changed,Moved on\r\n");
    }

    @Test void aLineWithNoPersonCameFromTheSystem() {
        String l = AuditCsvRules.line(new AuditCsvRules.Row(Instant.parse("2026-11-30T08:05:00Z"), null, AuditEntity.CUSTOMER, "Tau", AuditAction.UPDATED, null));
        assertThat(l.contains(",System,Customer,Tau,Updated,")).isTrue();
    }

    @Test void whatSomeoneTypedCannotRunAsAFormula() {
        String l = AuditCsvRules.line(new AuditCsvRules.Row(Instant.parse("2026-11-30T08:05:00Z"), "A", AuditEntity.CUSTOMER, "=cmd|' /C calc'!A0", AuditAction.CREATED, "+1"));
        assertThat(l.contains("'=cmd")).isTrue();
        assertThat(l.contains(",'+1")).isTrue();
    }

    @Test void fileNameShowsTheRange() {
        LocalDate today = LocalDate.of(2026, 11, 30);
        assertThat(AuditCsvRules.filename(null, null, today)).isEqualTo("crm-audit-2026-11-30.csv");
        assertThat(AuditCsvRules.filename(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 15), today)).isEqualTo("crm-audit-2026-11-01-to-2026-11-15.csv");
        assertThat(AuditCsvRules.filename(LocalDate.of(2026, 11, 1), null, today)).isEqualTo("crm-audit-2026-11-01-to-2026-11-30.csv");
        assertThat(AuditCsvRules.filename(null, LocalDate.of(2026, 11, 15), today)).isEqualTo("crm-audit-start-to-2026-11-15.csv");
    }

    @Test void theScreenAndTheExportShareOneFilterAndTheEndpointIsGuarded() throws Exception {
        String svc = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/crm/application/internal/CrmAuditService.java"));
        assertThat(svc.contains("Specification<CrmAuditEvent> spec = specification(tenantId, type, actorId, from, to);")).isTrue();
        String exp = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/crm/application/internal/CrmAuditExportService.java"));
        assertThat(exp.contains("CrmAuditService.specification(")).isTrue();
        assertThat(exp.contains("AuditRules.checkRange(from, to)")).isTrue();
        String ctl = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/crm/api/CrmAuditController.java"));
        int i = ctl.indexOf("@GetMapping(\"/csv\")");
        assertThat(i > 0 && ctl.substring(i, i + 120).contains("hasAuthority('CRM_AUDIT_READ')")).isTrue();
    }
}
