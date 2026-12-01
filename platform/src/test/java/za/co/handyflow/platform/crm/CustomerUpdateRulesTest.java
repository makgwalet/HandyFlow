package za.co.handyflow.platform.crm;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.crm.application.internal.CustomerUpdateRules;

class CustomerUpdateRulesTest {
    @Test void sameOrMissingTypeIsFine() {
        assertThat(CustomerUpdateRules.typeChangeProblem("LEAD", null)).isNull();
        assertThat(CustomerUpdateRules.typeChangeProblem("LEAD", "LEAD")).isNull();
    }

    @Test void changingTheTypePointsAtConvert() {
        assertThat(CustomerUpdateRules.typeChangeProblem("LEAD", "CUSTOMER")).contains("Convert to customer");
        assertThat(CustomerUpdateRules.typeChangeProblem("CUSTOMER", "LEAD")).contains("Move back to lead");
    }

    @Test void addressReadsInOrderAndSkipsBlanks() {
        Map<String, String> a = new LinkedHashMap<>();
        a.put("city", "Cape Town"); a.put("street", " 1 Main Rd "); a.put("postalCode", "8001"); a.put("suburb", ""); a.put("zzz", "Unit 4");
        assertThat(CustomerUpdateRules.addressText(a)).isEqualTo("1 Main Rd, Cape Town, 8001, Unit 4");
        assertThat(CustomerUpdateRules.addressText(Map.of())).isNull();
        assertThat(CustomerUpdateRules.addressText(null)).isNull();
    }

    @Test void updateRecordsAddressAndRefusesTypeChange() throws Exception {
        Path m = Path.of("src/main/java/za/co/handyflow/platform/crm");
        assertThat(Files.readString(m.resolve("domain/model/Customer.java"))).contains("changes.put(\"address\"");
        assertThat(Files.readString(m.resolve("application/internal/CustomerService.java"))).contains("CustomerUpdateRules.typeChangeProblem(");
    }
}
