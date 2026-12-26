package za.co.handyflow.platform.shared;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/** Every module that a company can remove counts its own records, in its own package. */
class ModuleRecordsCoverageTest {

    private static final Path MAIN = Path.of("src/main/java/za/co/handyflow/platform");
    private static final Pattern KEY = Pattern.compile("super\\(jdbc, \"([a-z_-]+)\""), SOLD = Pattern.compile("(?m)^ {4}\\('([a-z_-]+)', '\\w+', '\\w+', 'SOLD'");

    private static Map<String, String> counted() throws IOException {
        Map<String, String> out = new TreeMap<>();
        try (Stream<Path> files = Files.walk(MAIN)) {
            for (Path f : files.filter(p -> p.toString().endsWith("ModuleRecords.java")).toList()) {
                Matcher m = KEY.matcher(Files.readString(f));
                if (m.find()) assertNull(out.put(m.group(1), MAIN.relativize(f).getName(0).toString()), "two counts for " + m.group(1));
            }
        }
        return out;
    }

    @Test @DisplayName("A module sold without a count of its own could only say that the number is not known")
    void everySoldModuleHasOne() throws IOException {
        Matcher sold = SOLD.matcher(Files.readString(Path.of("src/main/resources/db/migration/V1526__module_catalogue_details.sql")));
        Map<String, String> counted = counted();
        int n = 0;
        for (; sold.find(); n++) assertTrue(counted.containsKey(sold.group(1)), "no ModuleRecords for " + sold.group(1));
        assertEquals(41, n);
    }

    @Test @DisplayName("Billing names no table of another module and never says that no data is affected")
    void billingKnowsNoTables() throws IOException {
        for (String f : List.of("billing/application/internal/ModuleService.java", "billing/application/internal/ModuleImpact.java")) {
            String s = Files.readString(MAIN.resolve(f));
            for (String table : List.of("hr_employees", "fleet_vehicles", "clinic_patients", "fuel_tanks")) assertFalse(s.contains(table), f + " names " + table);
            assertFalse(s.contains("No data will be affected"));
        }
    }

    @Test @DisplayName("Only a plain table name can be counted")
    void onlyATableName() {
        assertThrows(IllegalArgumentException.class, () -> new SqlModuleRecords.Kind(ModuleRecords.Group.RECORDS, "x", "users; DROP TABLE users", "tenant_id"));
        assertThrows(IllegalArgumentException.class, () -> new SqlModuleRecords.Kind(ModuleRecords.Group.RECORDS, "x", "users", "tenant_id = tenant_id OR id"));
    }
}
