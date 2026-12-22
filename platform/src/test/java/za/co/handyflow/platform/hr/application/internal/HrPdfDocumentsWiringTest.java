package za.co.handyflow.platform.hr.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Reads the source: the four HR documents no longer use iText, and every value reaches the page through the escaper. */
class HrPdfDocumentsWiringTest {

    private static final Path DIR = Path.of("src/main/java/za/co/handyflow/platform/hr/application/internal");
    private static final List<String> FILES = List.of("PayslipPdfGenerator", "Emp201PdfGenerator", "LetterPdfGenerator", "TaxCertificatePdfGenerator");

    private static String read(String name) throws IOException { return Files.readString(DIR.resolve(name + ".java")); }

    @Test
    @DisplayName("None of the four HR documents imports iText, and each prints through the shared renderer")
    void noItext() throws IOException {
        for (String f : FILES) {
            String s = read(f);
            assertThat(s.contains("com.itextpdf")).as(f).isFalse();
            assertThat(s.contains("new HtmlPdfDocumentRenderer()")).as(f).isTrue();
            assertThat(s.contains("renderer.print(")).as(f).isTrue();
        }
    }

    @Test
    @DisplayName("The payslip keeps the ID number and bank account masked")
    void payslipMasks() throws IOException {
        String s = read("PayslipPdfGenerator");
        assertThat(s.contains("HrPdfHtml.maskId(emp.getIdNumber())")).isTrue();
        assertThat(s.contains("HrPdfHtml.maskBankAccount(emp.getBankAccountNumber())")).isTrue();
        assertThat(HrPdfHtml.maskId("8001015009087")).isEqualTo("800101*****");
        assertThat(HrPdfHtml.maskBankAccount("1234567890")).isEqualTo("****7890");
        assertThat(HrPdfHtml.maskBankAccount("12")).isEqualTo("****");
    }

    @Test
    @DisplayName("Values added to the page by the generators are escaped")
    void valuesEscaped() throws IOException {
        String payslip = read("PayslipPdfGenerator");
        assertThat(payslip.contains(".append(esc(tenantName))")).isTrue();
        assertThat(payslip.contains("esc(info[i][1] != null ? info[i][1] : \"—\")")).isTrue();
        String letter = read("LetterPdfGenerator");
        assertThat(letter.contains("esc(head.name())")).isTrue();
        assertThat(letter.contains("esc(subject)")).isTrue();
        assertThat(letter.contains("escLines(t)")).isTrue();
        String cert = read("TaxCertificatePdfGenerator");
        assertThat(cert.contains("esc(l.description())")).isTrue();
        assertThat(cert.contains("esc(r)")).isTrue();
        String emp = read("Emp201PdfGenerator");
        assertThat(emp.contains("kv(b, \"Employer / Trading Name\", tenantName, true)")).isTrue();
        assertThat(emp.contains("append(\"</td><td>\").append(esc(value))")).isTrue();
        assertThat(emp.contains("esc(fmt(zar, emp201.getTotalPayable()))")).isTrue();
    }

    @Test
    @DisplayName("The EMP201 keeps its fixed payment instructions unchanged")
    void emp201Instructions() throws IOException {
        String s = read("Emp201PdfGenerator");
        for (String text : List.of("4048685083", "632005", "ABSA Bank", "South African Revenue Service", "(7th of the following month)"))
            assertThat(s.contains(text)).as(text).isTrue();
    }
}
