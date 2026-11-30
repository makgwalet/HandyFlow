package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** The customer's reference travels from the form to the draft, the response and the PDF. */
class CustomerReferenceWiringTest {

    private static final String M = "src/main/java/za/co/handyflow/platform/invoicing/";
    private static String read(String p) throws IOException { return Files.readString(Path.of(p)); }

    @Test void migrationEntityRequestAndResponseCarryIt() throws IOException {
        assertTrue(read("src/main/resources/db/migration/V988__invoice_customer_reference.sql").contains("customer_reference VARCHAR(100)"));
        String e = read(M + "domain/model/Invoice.java");
        assertTrue(e.contains("@Column(name = \"customer_reference\", length = 100)"));
        String setter = e.substring(e.indexOf("public void setCustomerReference("), e.indexOf("public void editDraft("));
        assertTrue(setter.contains("InvoiceStatus.DRAFT") && setter.contains("isEmpty() ? null"), "draft only; blank clears");
        assertTrue(read(M + "dto/InvoiceDocumentRequest.java").contains("@Size(max = 100"));
        assertTrue(read(M + "dto/InvoiceResponse.java").contains("String customerReference"));
        assertTrue(read(M + "application/internal/InvoiceQueryService.java").contains("inv.getCustomerReference()"));
    }

    @Test void savingADraftSetsItAndThePdfPrintsIt() throws IOException {
        String c = read(M + "application/internal/InvoiceComposeService.java");
        assertTrue(c.contains("invoice.setCustomerReference(req.customerReference())"));
        assertTrue(read(M + "application/internal/InvoicePdfService.java").contains("i.getCustomerReference()"));
        String t = read("src/main/resources/documents/invoice.html");
        assertTrue(t.contains("Your reference") && t.contains("doc.hasCustomerReference()"));
    }
}
