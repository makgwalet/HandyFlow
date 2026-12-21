package za.co.handyflow.platform.hr.domain.model;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class HrRoleTemplatesTest {

    @Test
    void keysAndNamesAreUnique() {
        List<HrRoleTemplates.Template> all = HrRoleTemplates.list();
        assertThat(all.size()).isEqualTo(6);
        assertThat(all.stream().map(HrRoleTemplates.Template::key).collect(Collectors.toSet()).size()).isEqualTo(all.size());
        assertThat(all.stream().map(HrRoleTemplates.Template::name).collect(Collectors.toSet()).size()).isEqualTo(all.size());
        assertThat(HrRoleTemplates.byKey("hr.officer").isPresent()).isTrue();
        assertThat(HrRoleTemplates.byKey("nope").isPresent()).isFalse();
        assertThat(HrRoleTemplates.byKey(null).isPresent()).isFalse();
    }

    @Test
    void everyPermissionIsOneThatTheDatabaseHas() throws IOException {
        String migrations;
        try (Stream<Path> files = Files.list(Path.of("src/main/resources/db/migration"))) {
            migrations = files.filter(f -> f.toString().endsWith(".sql")).map(f -> {
                try { return Files.readString(f); } catch (IOException e) { throw new RuntimeException(e); }
            }).collect(Collectors.joining("\n"));
        }
        for (HrRoleTemplates.Template t : HrRoleTemplates.list())
            for (String p : t.permissions())
                assertThat(migrations.contains("'" + p + "'")).as(t.key() + " " + p).isTrue();
    }

    @Test
    void noTemplateHoldsAPairThatOnePersonShouldNotHold() {
        for (HrRoleTemplates.Template t : HrRoleTemplates.list())
            assertThat(HrRoleTemplates.conflictsIn(t.permissions()).isEmpty()).as(t.key()).isTrue();
        assertThat(HrRoleTemplates.conflictsIn(Set.of("PAYROLL_PREPARE", "PAYROLL_APPROVE")).size()).isEqualTo(1);
        assertThat(HrRoleTemplates.conflictsIn(Set.of("PAYROLL_PREPARE", "PAYROLL_FINALISE")).size()).isEqualTo(1);
        assertThat(HrRoleTemplates.conflictsIn(Set.of("HR_COMPENSATION_MANAGE", "HR_COMPENSATION_APPROVE")).size()).isEqualTo(1);
        assertThat(HrRoleTemplates.conflictsIn(Set.of("PAYROLL_PREPARE")).isEmpty()).isTrue();
    }

    @Test
    void payAndPersonalDataStayWithTheRolesBuiltForThem() {
        for (HrRoleTemplates.Template t : HrRoleTemplates.list()) {
            Set<String> p = new HashSet<>(t.permissions());
            assertThat(p.contains("USER_READ") || p.contains("USER_UPDATE")).as(t.key()).isFalse();
            boolean payroll = t.key().startsWith("payroll.");
            assertThat(p.stream().anyMatch(x -> x.startsWith("PAYROLL_"))).as(t.key()).isEqualTo(payroll);
            if (!payroll) assertThat(p.stream().anyMatch(x -> x.startsWith("HR_COMPENSATION_"))).as(t.key()).isFalse();
        }
        assertThat(HrRoleTemplates.byKey("hr.officer").get().permissions().contains("HR_SENSITIVE_READ")).isFalse();
        assertThat(HrRoleTemplates.byKey("hr.manager").get().permissions().contains("HR_SENSITIVE_READ")).isTrue();
        assertThat(HrRoleTemplates.byKey("hr.team-lead").get().permissions().contains("HR_MANAGE")).isFalse();
    }

    @Test
    void thePayrollRolesKeepCalculatingApprovingAndFinalisingApart() {
        Set<String> prep = HrRoleTemplates.byKey("payroll.preparer").get().permissions();
        Set<String> appr = HrRoleTemplates.byKey("payroll.approver").get().permissions();
        Set<String> fin = HrRoleTemplates.byKey("payroll.finaliser").get().permissions();
        assertThat(prep.contains("PAYROLL_PREPARE") && !prep.contains("PAYROLL_APPROVE") && !prep.contains("PAYROLL_FINALISE")).isTrue();
        assertThat(appr.contains("PAYROLL_APPROVE") && !appr.contains("PAYROLL_PREPARE") && !appr.contains("PAYROLL_FINALISE")).isTrue();
        assertThat(fin.contains("PAYROLL_FINALISE") && !fin.contains("PAYROLL_PREPARE") && !fin.contains("PAYROLL_APPROVE")).isTrue();
        assertThat(fin.contains("PAYROLL_CONFIGURATION_ADMIN") || prep.contains("PAYROLL_CONFIGURATION_ADMIN") || appr.contains("PAYROLL_CONFIGURATION_ADMIN")).isFalse();
    }
}
