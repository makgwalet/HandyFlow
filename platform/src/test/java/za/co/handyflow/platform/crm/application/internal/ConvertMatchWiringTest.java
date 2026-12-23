package za.co.handyflow.platform.crm.application.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** Reads the source to check converting a lead looks for an existing customer first, and a match needs a reason. */
class ConvertMatchWiringTest {
    private static String read(String p) throws Exception { return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/crm/" + p)); }
    private static String method(String s, String sig) {
        int i = s.indexOf(sig); assertThat(i).isGreaterThan(-1);
        int j = s.indexOf("\n    @", i + sig.length()); return s.substring(i, j < 0 ? s.length() : j);
    }

    @Test
    void theServiceChecksBeforeSavingAndRecordsTheReason() throws Exception {
        String m = method(read("application/internal/CustomerService.java"), "public CustomerResponse convertToCustomer(TenantId tenantId, UUID id, String overrideReason)");
        int convert = m.indexOf("customer.convertToCustomer(currentUserId())");
        int match = m.indexOf("matchesFor(tenantId, customer)");
        int check = m.indexOf("ConvertMatchRules.checkOverride(matches, overrideReason)");
        int save = m.indexOf("customerRepository.save(customer)");
        int audit = m.indexOf("ConvertMatchRules.auditText(matches, reason)");
        assertThat(convert > -1 && match > convert && check > match && save > check && audit > save).isTrue();
    }

    @Test
    void theMatchSearchLooksAtOtherCustomersOnlyAndSkipsDismissedPairs() throws Exception {
        String s = read("application/internal/CustomerService.java");
        String m = method(s, "private java.util.List<ConvertMatchRules.Match> matchesFor");
        assertThat(m).contains("customerRepository.findConvertCandidates(tenantId, lead.getId(),").contains("dismissalRepository.findPairKeys(tenantId)")
                .contains("ConvertMatchRules.find(").contains("jaroWinkler(a, b) >= CustomerNameSimilarityChecker.THRESHOLD");
        String repo = read("domain/repository/CustomerRepository.java");
        int at = repo.indexOf("List<Object[]> findConvertCandidates");
        String q = repo.substring(repo.lastIndexOf("@Query(", at), at);
        assertThat(q).contains("c.deletedAt IS NULL").contains("c.customerType = za.co.handyflow.platform.crm.domain.model.CustomerType.CUSTOMER").contains("c.id <> :excludeId").contains("c.tenantId = :tenantId");
    }

    @Test
    void theCheckIsReadOnlyAndTheControllerPassesTheReason() throws Exception {
        String s = read("application/internal/CustomerService.java");
        int i = s.indexOf("public za.co.handyflow.platform.crm.dto.ConvertCheckResponse convertCheck");
        assertThat(s.substring(s.lastIndexOf("@Transactional", i), i)).contains("readOnly = true");
        assertThat(s.substring(i, i + 400).contains("save(")).isFalse();
        String c = read("api/CustomerController.java");
        assertThat(Pattern.compile("@GetMapping\\(\"/\\{id\\}/convert-check\"\\)\\s+@PreAuthorize\\(\"hasAuthority\\('CUSTOMER_UPDATE'\\)\"\\)").matcher(c).find()).isTrue();
        assertThat(Pattern.compile("@PostMapping\\(\"/\\{id\\}/convert\"\\)\\s+@PreAuthorize\\(\"hasAuthority\\('CUSTOMER_UPDATE'\\)\"\\)").matcher(c).find()).isTrue();
        assertThat(c).contains("@RequestBody(required = false) za.co.handyflow.platform.crm.dto.ConvertRequest request")
                .contains("customerService.convertToCustomer(TenantContext.getTenantIdAsObject(), id, request == null ? null : request.overrideReason())");
    }

    @Test
    void noOtherCallerConvertsWithoutTheCheck() throws Exception {
        try (var files = Files.walk(Path.of("src/main/java"))) {
            for (Path p : (Iterable<Path>) files.filter(f -> f.toString().endsWith(".java"))::iterator) {
                String t = Files.readString(p);
                if (p.endsWith("Customer.java") || p.endsWith("CustomerService.java") || p.endsWith("CustomerController.java")) continue;
                assertThat(t.contains(".convertToCustomer(")).isFalse();
            }
        }
    }
}
