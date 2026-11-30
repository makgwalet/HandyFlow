package za.co.handyflow.platform.catalogue.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.catalogue.domain.model.LabelRules.*;

class LabelRulesTest {
    @Test
    void recognisesTheBarcodeType() {
        assertThat(LabelRules.kind("5901234123457")).isEqualTo(Kind.EAN_13);
        assertThat(LabelRules.kind("96385074")).isEqualTo(Kind.EAN_8);
        assertThat(LabelRules.kind("5901234123458")).isEqualTo(Kind.CODE_128);   // bad check digit: still printable as Code 128
        assertThat(LabelRules.kind("CEM-50")).isEqualTo(Kind.CODE_128);
        assertThat(LabelRules.kind("")).isEqualTo(Kind.NONE);
        assertThat(LabelRules.kind(null)).isEqualTo(Kind.NONE);
        assertThat(LabelRules.kind("naïve")).isEqualTo(Kind.NONE);
    }

    @Test
    void usesTheSkuWhenThereIsNoBarcode() {
        assertThat(LabelRules.codeFor("5901234123457", "X")).isEqualTo("5901234123457");
        assertThat(LabelRules.codeFor(null, "CEM-50")).isEqualTo("CEM-50");
        assertThat(LabelRules.codeFor("", " ")).isNull();
    }

    @Test
    void layoutFillsASheetThenStartsANewPage() {
        var p = Preset.L7160;
        var slots = LabelRules.layout(List.of(new Want(0, 20), new Want(1, 3)), p, 0);
        assertThat(slots.size()).isEqualTo(23);
        assertThat(slots.get(20).page()).isEqualTo(0);
        assertThat(slots.get(21).page()).isEqualTo(1);
        assertThat(slots.get(21).position()).isEqualTo(0);
        assertThat(LabelRules.pageCount(slots)).isEqualTo(2);
    }

    @Test
    void aPartlyUsedSheetCanBeContinued() {
        var p = Preset.L7160;
        int start = LabelRules.startPosition(p, 20);
        var slots = LabelRules.layout(List.of(new Want(0, 3)), p, start);
        assertThat(slots.get(0).position()).isEqualTo(19);
        assertThat(slots.get(1).page()).isEqualTo(0);
        assertThat(slots.get(1).position()).isEqualTo(20);
        assertThat(slots.get(2).page()).isEqualTo(1);
        assertThat(slots.get(0).col(p)).isEqualTo(1);
        assertThat(slots.get(0).row(p)).isEqualTo(6);
    }

    @Test
    void refusesWhatCannotBePrinted() {
        assertThatThrownBy(() -> LabelRules.startPosition(Preset.L7160, 22)).hasMessageContaining("between 1 and 21");
        assertThatThrownBy(() -> LabelRules.copies(0)).hasMessageContaining("between 1 and");
        assertThatThrownBy(() -> LabelRules.layout(List.of(new Want(0, 100), new Want(1, 100), new Want(2, 100), new Want(3, 100), new Want(4, 100),
                new Want(5, 100), new Want(6, 100), new Want(7, 100), new Want(8, 100), new Want(9, 100), new Want(10, 1)), Preset.L7160, 0)).hasMessageContaining("most in one go");
        assertThatThrownBy(() -> LabelRules.layout(List.of(), Preset.L7160, 0)).hasMessageContaining("at least one");
        assertThatThrownBy(() -> LabelRules.preset("nope")).hasMessageContaining("Unknown label sheet");
        assertThat(LabelRules.preset(null)).isEqualTo(Preset.L7160);
    }

    @Test
    void labelsStayInsideTheA4Sheet() {
        for (Preset p : Preset.values()) {
            assertThat(p.xMm(p.cols - 1) + p.widthMm <= 210.01).as(p + " width").isTrue();
            assertThat(p.yMm(p.rows - 1) + p.heightMm <= 297.01).as(p + " height").isTrue();
        }
    }
}
