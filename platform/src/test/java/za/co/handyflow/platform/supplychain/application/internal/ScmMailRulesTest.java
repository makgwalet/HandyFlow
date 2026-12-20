package za.co.handyflow.platform.supplychain.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class ScmMailRulesTest {
    @Test void randAndForeignMoney() {
        assertThat(ScmMailRules.money(new BigDecimal("12345.5"), "ZAR")).isEqualTo("R\u00A012\u00A0345.50");
        assertThat(ScmMailRules.money(new BigDecimal("99"), null)).isEqualTo("R\u00A099.00");
        assertThat(ScmMailRules.money(new BigDecimal("1500"), "usd")).isEqualTo("USD\u00A01\u00A0500.00");
        assertThat(ScmMailRules.money(null, "ZAR")).isEmpty();
    }
    @Test void daysAndSubjects() {
        assertThat(ScmMailRules.day(LocalDate.of(2026, 12, 5))).isEqualTo("5 December 2026");
        assertThat(ScmMailRules.day(null)).isEmpty();
        assertThat(ScmMailRules.poSubject("PO-00042", "Acme Build")).isEqualTo("Purchase order PO-00042 from Acme Build");
        assertThat(ScmMailRules.poSubject("PO-00042", " ")).isEqualTo("Purchase order PO-00042");
        assertThat(ScmMailRules.rfqSubject("RFQ-1", "Cement")).isEqualTo("Request for quotation RFQ-1 — Cement");
    }
}
