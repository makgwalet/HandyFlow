package za.co.handyflow.platform.fleet.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.fleet.application.internal.JobCardModel.Line;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class JobCardModelTest {

    private static final ZonedDateTime NOW = ZonedDateTime.of(2026, 12, 1, 14, 2, 0, 0, ZoneId.of("Africa/Johannesburg"));

    private static Line line(String type, String desc, String part, String qty, String cost) {
        return new Line(type, desc, part, "Lucky Shabangu", new BigDecimal(qty), new BigDecimal(cost));
    }

    private static JobCardModel.Input input(List<Line> lines, BigDecimal quoted) {
        return new JobCardModel.Input("Kalahari Haulage", "WO-2026-0377", "WO-2026-0377", "IN_PROGRESS", "HIGH", "REPAIR",
                LocalDate.of(2026, 12, 1), null, "JK 17 LP GP", "Volvo FH 440", "YV2RT40A9KB914332", 412806, null,
                null, null, null, null, "GTT-Q-55102", "Defect repair", "Tyres and lamp", null, lines, quoted, null, null);
    }

    private static final List<Line> SAMPLE = List.of(
            line("LABOUR", "Fit and balance", null, "1.5", "680"),
            line("LABOUR", "Alignment", null, "1", "680"),
            line("LABOUR", "Tail-lamp", null, "0.5", "680"),
            line("PART", "Steer tyre", "BS-R249-315", "2", "7450"),
            line("PART", "Valves", "SUN-VLV-HD", "1", "185"),
            line("PART", "Lamp RH", "VO-82156772", "1", "1640"),
            line("SUBLET", "Casing levy", null, "2", "45"));

    @Test
    void totalsMatchTheSampleJobCard() {
        JobCardModel m = JobCardModel.of(input(SAMPLE, new BigDecimal("19200")), NOW);
        assertThat(m.labour()).isEqualTo("R 2 040.00");
        assertThat(m.parts()).isEqualTo("R 16 725.00");
        assertThat(m.sublet()).isEqualTo("R 90.00");
        assertThat(m.subtotal()).isEqualTo("R 18 855.00");
        assertThat(m.vat()).isEqualTo("R 2 828.25");
        assertThat(m.total()).isEqualTo("R 21 683.25");
        assertThat(m.variance()).isEqualTo("−R 345.00 (−1.8%)");
        assertThat(m.overQuote()).isFalse();
        assertThat(m.sections()).extracting(JobCardModel.Section::title).containsExactly("Labour", "Parts", "Sublet and other");
    }

    @Test
    void overQuoteIsFlagged() {
        JobCardModel m = JobCardModel.of(input(SAMPLE, new BigDecimal("15000")), NOW);
        assertThat(m.overQuote()).isTrue();
        assertThat(m.variance()).startsWith("+R 3 855.00");
    }

    @Test
    void noQuoteAndNoLinesStillRender() {
        JobCardModel m = JobCardModel.of(input(List.of(), null), NOW);
        assertThat(m.quoted()).isEqualTo("No quote recorded");
        assertThat(m.variance()).isEmpty();
        assertThat(m.sections()).isEmpty();
        assertThat(m.total()).isEqualTo("R 0.00");
        assertThat(m.footerText()).contains("WO-2026-0377").contains(m.fingerprint());
    }

    @Test
    void purchaseOrderNumberFollowsTheWorkOrder() {
        assertThat(JobCardPdfService.purchaseOrderNumber("WO-2026-0377")).isEqualTo("PO-2026-0377");
    }

    @Test
    void purchaseOrderCarriesItsOwnNumberAndTheWorkOrder() {
        JobCardModel.Input in = input(SAMPLE, new BigDecimal("19200"));
        JobCardModel.Input po = new JobCardModel.Input(in.company(), "PO-2026-0377", "WO-2026-0377", in.status(), in.priority(), in.type(),
                in.date(), in.requiredBy(), in.registration(), in.vehicle(), in.vin(), in.odometerIn(), in.engineHours(),
                "Germiston Truck & Tyre CC", in.technician(), in.started(), in.completed(), in.quoteRef(), in.title(),
                in.description(), in.completionNotes(), in.lines(), in.quoted(), in.approvedAt(), in.approvalNote());
        JobCardModel m = JobCardModel.of(po, NOW);
        assertThat(m.docNumber()).isEqualTo("PO-2026-0377");
        assertThat(m.workOrderRef()).isEqualTo("WO-2026-0377");
        assertThat(m.footerText()).startsWith("PO-2026-0377");
        assertThat(m.total()).isEqualTo("R 21 683.25");
    }
}
