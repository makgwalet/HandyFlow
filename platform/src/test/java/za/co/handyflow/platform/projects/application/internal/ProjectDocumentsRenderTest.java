package za.co.handyflow.platform.projects.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.projects.application.internal.ProjectDocModels.*;
import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.shared.document.HtmlPdfDocumentRenderer;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Prints each Projects template for real: catches a broken template and checks tenant words cannot inject markup. */
class ProjectDocumentsRenderTest {

    static final ZonedDateTime NOW = ZonedDateTime.of(2026, 12, 11, 15, 30, 0, 0, ZoneId.of("Africa/Johannesburg"));
    HtmlPdfDocumentRenderer r = new HtmlPdfDocumentRenderer();
    DocumentBranding brand = DocumentBranding.of("Acme <b>Build</b>", "TEAL", null, null, true);

    private void assertPdf(byte[] pdf) {
        assertTrue(pdf.length > 1000);
        assertEquals("%PDF", new String(pdf, 0, 4, StandardCharsets.US_ASCII));
    }

    @Test void riskRegisterPrintsAndEscapesText() {
        var in = List.of(new RiskIn("RK0001", "<script>alert(1)</script>", "SITE", 4, 5, "RED", "OPEN", "Pump", "Thabo", true));
        RiskDoc doc = ProjectDocModels.risks(brand.companyName(), "Mall", "PRJ-1", "Client", "Sandton", in, NOW);
        String html = r.html("projects-risk-register", Map.of("doc", doc, "brand", brand));
        assertFalse(html.contains("<script>alert"));
        assertTrue(html.contains("&lt;script&gt;"));
        assertTrue(html.contains("RK0001"));
        assertPdf(r.pdf("projects-risk-register", Map.of("doc", doc, "brand", brand)));
    }

    @Test void snagListPrints() {
        var in = List.of(new SnagIn("SN0001", "Crack", "HIGH", "OPEN", "Hall", "Sipho", LocalDate.of(2026, 12, 20)));
        assertPdf(r.pdf("projects-snag-list", Map.of("doc", ProjectDocModels.snags("Acme", "Mall", "PRJ-1", null, null, in, NOW), "brand", brand)));
    }

    @Test void siteDiaryPrints() {
        var in = new DiaryIn(LocalDate.of(2026, 12, 10), "Sipho", 12, 15, "Rain", new BigDecimal("18"), "Poured slab", null, null, null, null, null, null);
        assertPdf(r.pdf("projects-site-diary", Map.of("doc", ProjectDocModels.diary("Acme", "Mall", "PRJ-1", "Client", "Sandton", in, NOW), "brand", brand)));
    }

    @Test void changeOrderPrintsApprovedAndPending() {
        for (String status : new String[]{"PENDING", "APPROVED"}) {
            var in = new ChangeIn("CO-1", "Extra wall", status, "More brick", "Client asked", new BigDecimal("1500"), 3, "Boss");
            assertPdf(r.pdf("projects-change-order", Map.of("doc", ProjectDocModels.change("Acme", "Mall", "PRJ-1", null, null, in, NOW), "brand", brand)));
        }
    }
}
