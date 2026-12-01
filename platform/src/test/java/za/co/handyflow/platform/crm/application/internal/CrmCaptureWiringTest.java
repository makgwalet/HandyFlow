package za.co.handyflow.platform.crm.application.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** Reads the source to check a similar name can be overridden, and a web enquiry is attached or flagged instead of dropped. */
class CrmCaptureWiringTest {
    private static String read(String p) throws Exception { return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/crm/" + p)); }

    @Test
    void createTakesAConfirmFlagAndThePlainOverloadStillRefuses() throws Exception {
        String s = read("application/internal/CustomerService.java");
        assertThat(s).contains("createCustomer(TenantId tenantId, CreateCustomerRequest request) {\n        return create(tenantId, request, DuplicateMode.REFUSE);")
                .contains("boolean confirmNotDuplicate").contains("confirmNotDuplicate ? DuplicateMode.ALLOW : DuplicateMode.REFUSE")
                .contains("DuplicateRules.similarMessage(similarTo, request.name())");
    }

    @Test
    void theEmailRuleStaysHardEvenWhenTheNameIsConfirmed() throws Exception {
        String s = read("application/internal/CustomerService.java");
        int email = s.indexOf("customerRepository.existsActiveByEmail(tenantId, normalised)");
        assertThat(email).isGreaterThan(s.indexOf("private CustomerResponse create(")).isLessThan(s.indexOf("similarityChecker.findProbableDuplicate"));
    }

    @Test
    void theControllerPassesConfirmDuplicateFromTheQuery() throws Exception {
        String s = read("api/CustomerController.java");
        assertThat(s).contains("@RequestParam(defaultValue = \"false\") boolean confirmDuplicate")
                .contains("customerService.createCustomer(tenantId, request, confirmDuplicate)");
    }

    @Test
    void aKnownEmailGetsTheEnquiryOnItsRecordAndTheOwnerIsTold() throws Exception {
        String s = read("application/internal/CustomerService.java");
        assertThat(s).contains("public boolean attachEnquiry(").contains("findActiveByEmail(tenantId, email.strip().toLowerCase())")
                .contains("customer.addNote(DuplicateRules.enquiryNote(capturedDetails)").contains("notifyEnquiry(tenantId, customer);");
        assertThat(read("domain/repository/CustomerRepository.java")).contains("Optional<Customer> findActiveByEmail(");
    }

    @Test
    void theCaptureAttachesFirstThenCreatesWithoutRefusingSimilarNames() throws Exception {
        String s = read("application/internal/LeadCaptureService.java");
        assertThat(s.indexOf("attachEnquiry(")).isGreaterThan(0).isLessThan(s.indexOf("createFromCapture("));
        assertThat(s).contains("\"ATTACHED\"").doesNotContain("existsActiveByEmail(tenantId, clean.email())").doesNotContain("createCustomer(");
    }

    @Test
    void aSimilarNameFromTheWebIsCreatedAndFlagged() throws Exception {
        String s = read("application/internal/CustomerService.java");
        assertThat(s).contains("DuplicateMode.ALLOW_AND_FLAG").contains("DuplicateRules.possibleDuplicateNote(similarTo)");
    }

    @Test
    void theWebCaptureRefusesATenantWithoutCrm() throws Exception {
        String s = read("application/internal/LeadCaptureService.java");
        assertThat(s).contains("!featureGuard.hasModule(\"crm\")").contains("HttpStatus.FORBIDDEN");
        assertThat(s.indexOf("TenantContext.setTenantId(")).isLessThan(s.indexOf("featureGuard.hasModule"));
    }
}
