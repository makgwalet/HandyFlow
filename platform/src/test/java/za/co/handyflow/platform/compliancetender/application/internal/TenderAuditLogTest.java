package za.co.handyflow.platform.compliancetender.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class TenderAuditLogTest {

    private static final TenantId TENANT = TenantId.generate();
    @Mock private AuditTrailFacade trail;

    @Test
    @DisplayName("a pair with no value is left out, because the shared trail's Map.of would refuse it")
    void details_skipsNulls() {
        assertThat(TenderAuditLog.details("a", "x", "b", null, "c", 3)).containsOnlyKeys("a", "c");
    }

    @Test
    @DisplayName("dates, ids and money are stored as text so the stored JSON reads the same everywhere")
    void details_storesDatesIdsAndMoneyAsText() {
        UUID id = UUID.randomUUID();
        Map<String, Object> d = TenderAuditLog.details("closing", LocalDate.of(2026, 12, 31), "id", id, "value", new BigDecimal("100.50"), "flag", true);
        assertThat(d).containsEntry("closing", "2026-12-31").containsEntry("id", id.toString()).containsEntry("value", "100.50").containsEntry("flag", true);
    }

    @Test
    void details_oddNumberOfArguments_isAProgrammingError() {
        assertThatThrownBy(() -> TenderAuditLog.details("a")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("tender actions are filed against the tender, document actions against the document")
    void filesAgainstTheRightItem() {
        UUID tender = UUID.randomUUID();
        UUID doc = UUID.randomUUID();
        TenderAuditLog log = new TenderAuditLog(trail);

        log.tender(TENANT, "TENDER_CREATED", tender, null, Map.of("name", "N"));
        log.document(TENANT, "COMPLIANCE_DOCUMENT_DELETED", doc, Map.of("documentType", "Tax Clearance"), null);

        verify(trail).record(TENANT, "TENDER_CREATED", "TENDER", tender, null, Map.of("name", "N"));
        verify(trail).record(TENANT, "COMPLIANCE_DOCUMENT_DELETED", "COMPLIANCE_DOCUMENT", doc, Map.of("documentType", "Tax Clearance"), null);
    }
}
