package za.co.handyflow.platform.projects.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.projects.application.internal.ProjectDocModels.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ProjectDocModelsTest {

    static final ZonedDateTime NOW = ZonedDateTime.of(2026, 12, 11, 15, 30, 0, 0, ZoneId.of("Africa/Johannesburg"));

    @Test void randAndDaysAndDates() {
        assertEquals("R 12 345.60", ProjectDocModels.rand(new BigDecimal("12345.6")));
        assertEquals("-R 500.00", ProjectDocModels.rand(new BigDecimal("-500")));
        assertEquals("1 day", ProjectDocModels.days(1));
        assertEquals("0 days", ProjectDocModels.days(0));
        assertEquals("11 Dec 2026", ProjectDocModels.date(LocalDate.of(2026, 12, 11)));
        assertEquals("—", ProjectDocModels.date(null));
    }

    @Test void riskRegisterCountsOnlyOpenRisksAndScores() {
        var in = List.of(
                new RiskIn("RK0001", "Flooding", "SITE", 4, 5, "RED", "OPEN", "Pump", "Thabo", true),
                new RiskIn("RK0002", "Delay", null, 2, 2, "RED", "CLOSED", null, null, false),
                new RiskIn(null, "Theft", "SITE", 3, 3, "AMBER", "OPEN", null, null, false));
        RiskDoc d = ProjectDocModels.risks("Acme Build", "Mall", "PRJ-1", "Client", null, in, NOW);
        assertEquals("1 red, 1 amber and 0 green risks are open.", d.summary());
        assertEquals("20", d.rows().get(0).score());
        assertEquals("bad", d.rows().get(0).tone());
        assertEquals("—", d.rows().get(1).owner());
        assertEquals("—", d.rows().get(2).number());
        assertEquals("Yes", d.rows().get(0).ohsa());
        assertEquals("Acme Build · PRJ-1", d.head().footerLine());
        assertEquals("Issued 11 Dec 2026 15:30 SAST", d.head().issuedLine());
    }

    @Test void snagListCountsOpenAndMarksSeverity() {
        var in = List.of(new SnagIn("S1", "Crack", "HIGH", "OPEN", null, null, null),
                new SnagIn("S2", "Paint", "LOW", "CLOSED", "Hall", "Sipho", LocalDate.of(2026, 12, 20)));
        SnagDoc d = ProjectDocModels.snags("Acme", "Mall", "PRJ-1", null, null, in, NOW);
        assertEquals("2 items, 1 still open.", d.summary());
        assertEquals("bad", d.rows().get(0).tone());
        assertEquals("ok", d.rows().get(1).tone());
        assertEquals("20 Dec 2026", d.rows().get(1).due());
    }

    @Test void diaryDropsEmptySectionsAndKeepsSignatureBoxes() {
        var in = new DiaryIn(LocalDate.of(2026, 12, 10), "Sipho", 12, 15, "Rain", new BigDecimal("18.0"), "Poured slab", " ", null, null, null, null, null);
        DiaryDoc d = ProjectDocModels.diary("Acme", "Mall", "PRJ-1", "Client", "Sandton", in, NOW);
        assertEquals(1, d.sections().size());
        assertEquals("Work done", d.sections().get(0).title());
        assertEquals("12 of 15 planned", d.head().meta().get(2).value());
        assertEquals("Rain, 18 °C", d.head().meta().get(3).value());
        assertEquals(3, d.signers().size());
    }

    @Test void changeOrderShowsApproverOnlyWhenApproved() {
        var pending = new ChangeIn("CO-1", "Extra wall", "PENDING", "d", null, new BigDecimal("1500"), 3, "Boss");
        ChangeDoc a = ProjectDocModels.change("Acme", "Mall", "PRJ-1", null, null, pending, NOW);
        assertNull(a.approvedBy());
        assertEquals("R 1 500.00", a.costImpact());
        assertEquals("bad", a.costTone());
        assertEquals("3 working days", a.scheduleImpact());
        var done = new ChangeIn("CO-1", "Extra wall", "APPROVED", "d", "r", new BigDecimal("-200"), 0, "Boss");
        ChangeDoc b = ProjectDocModels.change("Acme", "Mall", "PRJ-1", null, null, done, NOW);
        assertEquals("Boss", b.approvedBy());
        assertEquals("ok", b.costTone());
        assertEquals(2, b.sections().size());
    }
}
