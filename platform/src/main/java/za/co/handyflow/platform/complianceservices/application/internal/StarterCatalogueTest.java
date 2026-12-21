package za.co.handyflow.platform.complianceservices.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.complianceservices.domain.model.ComplianceObligationVersion;
import za.co.handyflow.platform.complianceservices.domain.model.DueDateRules;
import za.co.handyflow.platform.complianceservices.domain.model.ObligationRules;
import za.co.handyflow.platform.complianceservices.dto.ObligationDtos.ConditionInput;
import za.co.handyflow.platform.complianceservices.dto.ObligationDtos.CreateObligationRequest;
import za.co.handyflow.platform.complianceservices.dto.ObligationDtos.SaveVersionRequest;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class StarterCatalogueTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 21);

    @Test
    @DisplayName("every starter obligation passes the same checks a person's draft does, and its date rule works")
    void allValid() {
        var codes = new HashSet<String>();
        for (CreateObligationRequest r : StarterCatalogue.all()) {
            assertThat(codes.add(ObligationRules.code(r.code()))).as("unique " + r.code()).isTrue();
            SaveVersionRequest v = r.version();
            var draft = ComplianceObligationVersion.draft(TenantId.generate(), UUID.randomUUID(), 1, UUID.randomUUID());
            draft.edit(new ComplianceObligationVersion.Content(v.name(), v.description(), v.legalSource(), v.regulator(), v.jurisdiction(), v.frequency(), v.dueRuleType(),
                    v.dueMonth(), v.dueDay(), v.dueOffsetDays(), v.dueOffsetMonths(), v.validityMonths(), v.riskLevel(), v.responsibleRole(), v.guidance(), v.changeSummary()), null);
            assertThat(draft.isDraft()).isTrue();
            List<ObligationRules.Condition> cs = new ArrayList<>();
            for (ConditionInput c : v.conditions()) cs.add(ObligationRules.condition(c.field(), c.operator(), c.value()));
            ObligationRules.consistent(cs);
            // with the key dates known, a year ahead gives at least one date
            var res = DueDateRules.between(new DueDateRules.Rule(v.dueRuleType(), v.dueMonth(), v.dueDay(), v.dueOffsetDays(), v.dueOffsetMonths()),
                    new DueDateRules.Inputs(2, LocalDate.of(2019, 6, 12)), TODAY, TODAY.plusMonths(12), x -> false);
            assertThat(res.reason()).as(r.code()).isNull();
            assertThat(res.dates()).as(r.code()).isNotEmpty();
            assertThat(v.guidance()).contains("check the date");
        }
    }

    @Test
    @DisplayName("the monthly rules give twelve dates a year, the two-monthly VAT rules six, EMP501 and COIDA one")
    void counts() {
        var in = new DueDateRules.Inputs(2, LocalDate.of(2019, 6, 12));
        for (CreateObligationRequest r : StarterCatalogue.all()) {
            SaveVersionRequest v = r.version();
            int n = DueDateRules.between(new DueDateRules.Rule(v.dueRuleType(), v.dueMonth(), v.dueDay(), v.dueOffsetDays(), v.dueOffsetMonths()), in, TODAY, TODAY.plusMonths(12).minusDays(1), x -> false).dates().size();
            switch (r.code()) {
                case "EMP201", "VAT201-CAT-C" -> assertThat(n).as(r.code()).isEqualTo(12);
                case "VAT201-CAT-A", "VAT201-CAT-B" -> assertThat(n).as(r.code()).isEqualTo(6);
                case "EMP501-ANNUAL", "EMP501-INTERIM", "COIDA-ROE", "ITR14", "CIPC-AR" -> assertThat(n).as(r.code()).isEqualTo(1);
                case "IRP6" -> assertThat(n).as(r.code()).isEqualTo(2);
                default -> { }
            }
        }
    }
}
