package za.co.handyflow.platform.hr.domain.model;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class PayRunPointRulesTest {
    private static final UUID A = UUID.randomUUID(), B = UUID.randomUUID();
    private static final Map<String, UUID> LABELS = Map.of("Thandi Dube (E1)", A, "Sipho Zulu (E2)", B);

    @Test void aPointBelongsToThePersonWhoseLabelItStartsWith() {
        assertThat(PayRunPointRules.employeeFor("Thandi Dube (E1): paid 12 of 22 working days", LABELS).equals(A)).isTrue();
        assertThat(PayRunPointRules.employeeFor("Sipho Zulu (E2): 2 day(s) of unpaid leave deducted (400.00).", LABELS).equals(B)).isTrue();
    }

    @Test void otherPointsBelongToTheRun() {
        assertThat(PayRunPointRules.employeeFor("2 overtime claim(s) are still waiting for approval.", LABELS) == null).isTrue();
        assertThat(PayRunPointRules.employeeFor("Someone Else (E9): paid 5 days", LABELS) == null).as("a label no one on the run has").isTrue();
        assertThat(PayRunPointRules.employeeFor("Thandi Dube (E1) paid 5 days", LABELS) == null).as("no colon after the label").isTrue();
        assertThat(PayRunPointRules.employeeFor("The deduction (R100): not taken", LABELS) == null).isTrue();
        assertThat(PayRunPointRules.employeeFor(null, LABELS) == null && PayRunPointRules.employeeFor("x", null) == null).isTrue();
    }

    @Test void aLabelInsideTheMessageDoesNotMoveThePoint() {
        assertThat(PayRunPointRules.employeeFor("The run covers Thandi Dube (E1): see her payslip", LABELS) == null).isTrue();
        assertThat(PayRunPointRules.employeeFor("Sipho Zulu (E2): note about Thandi Dube (E1): x", LABELS).equals(B)).isTrue();
    }

    @Test void theLabelIsTakenOffForTheScreenAndNothingElseChanges() {
        assertThat(PayRunPointRules.withoutLabel("Thandi Dube (E1): paid 12 of 22 working days").equals("paid 12 of 22 working days")).isTrue();
        assertThat(PayRunPointRules.withoutLabel("Sipho Zulu (E2): the deduction \"Loan\" (R100): not taken").equals("the deduction \"Loan\" (R100): not taken")).isTrue();
        assertThat(PayRunPointRules.withoutLabel("A run-wide point").equals("A run-wide point")).isTrue();
        assertThat(PayRunPointRules.withoutLabel(null) == null).isTrue();
        assertThat(PayRunPointRules.label("Thandi Dube", "E1").equals("Thandi Dube (E1)")).isTrue();
    }
}
