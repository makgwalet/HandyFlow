package za.co.handyflow.platform.hr.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** The HR documents are wired the way the redesign needs, checked on the source text (no Spring, no PDF engine needed). */
class HrDocumentsWiringTest {

    private static final Path MAIN = Path.of("src/main/java/za/co/handyflow/platform/hr");

    private static String read(String relative) throws IOException {
        return Files.readString(MAIN.resolve(relative));
    }

    @Test
    void noHrCodeImportsIText() throws IOException {
        try (Stream<Path> files = Files.walk(MAIN)) {
            for (Path f : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                assertThat(Files.readString(f).contains("com.itextpdf")).as(f.toString()).isFalse();
            }
        }
    }

    @Test
    void everyGeneratorPrintsThroughTheSharedPassThroughTemplate() throws IOException {
        for (String g : List.of("PayslipPdfGenerator", "Emp201PdfGenerator", "LetterPdfGenerator", "TaxCertificatePdfGenerator")) {
            assertThat(read("application/internal/" + g + ".java")).as(g).contains("renderer.pdf(\"hr-document\"");
        }
        String template = Files.readString(Path.of("src/main/resources/documents/hr-document.html"));
        assertThat(template).contains("th:utext=\"${html}\"");
    }

    @Test
    void emp201CarriesNoBankAccountAndPointsToThePaymentReference() throws IOException {
        String all = read("application/internal/Emp201Document.java") + read("application/internal/Emp201PdfGenerator.java");
        assertThat(all.contains("4048685083")).isFalse();
        assertThat(all.contains("ABSA")).isFalse();
        assertThat(all).contains("payment reference number").contains("Do not use the PAYE reference");
    }

    @Test
    void payslipDownloadsKeepTheirGuardsAndAreNotCached() throws IOException {
        String hr = read("api/HrController.java");
        String self = read("api/HrSelfServiceController.java");
        assertThat(hr).contains("\"ACTIVE\".equals(emp.getStatus())").contains("no-store")
                .contains("payslipPdfGenerator.generate(tenantId, slip, emp, run, leave, today)");
        assertThat(self).contains("no-store").contains("payslipPdfGenerator.generate(tenantId, src.slip(), src.employee(), src.run(), leave, today)");
        // The signed-in person's own payslip only: the id is checked by payslipForPdf before any PDF is made.
        assertThat(self.indexOf("self.payslipForPdf(") < self.indexOf("payslipPdfGenerator.generate(")).isTrue();
    }

    @Test
    void leaveCannotStopAPayslipFromDownloading() throws IOException {
        assertThat(read("api/HrController.java")).contains("catch (RuntimeException e)");
        assertThat(read("api/HrSelfServiceController.java")).contains("catch (RuntimeException e)");
    }

    @Test
    void theClockIsTheSouthAfricanOne() throws IOException {
        for (String f : List.of("application/internal/Emp201PdfGenerator.java", "application/internal/TaxCertificateDocument.java")) {
            String s = read(f);
            assertThat(s.contains("LocalDate.now(")).as(f).isFalse();
            assertThat(s.contains("ZoneId.of(")).as(f).isFalse();
        }
    }
}
