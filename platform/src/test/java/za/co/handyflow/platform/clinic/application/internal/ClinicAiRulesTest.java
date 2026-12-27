package za.co.handyflow.platform.clinic.application.internal;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/** Clinic AI (0994, CLN-03): what may be sent, and the wiring of the practice switch. */
class ClinicAiRulesTest {

    private static final String ROOT = "src/main/java/za/co/handyflow/platform/clinic/";
    private static String read(String rel) throws Exception { return Files.readString(Path.of(ROOT + rel)); }
    private static String strip(String src) { return src.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", ""); }
    private static int count(String s, String sub) { int n = 0, i = 0; while ((i = s.indexOf(sub, i)) >= 0) { n++; i += sub.length(); } return n; }
    private static String method(String src, String marker, String stopAt) {
        int at = src.indexOf(marker);
        assertThat(at >= 0).isTrue();
        int next = src.indexOf(stopAt, at + marker.length());
        return src.substring(at, next < 0 ? src.length() : next);
    }

    @Test
    void promptHoldsResultsAndNoPatientDetails() {
        String p = ClinicAiRules.labPrompt("AMPATH", Instant.parse("2026-12-20T08:00:00Z"), "{\"HbA1c\":\"7.1\"}");
        assertThat(p.contains("Lab source: AMPATH")).isTrue();
        assertThat(p.contains("Collected: 2026-12-20T08:00:00Z")).isTrue();
        assertThat(p.contains("{\"HbA1c\":\"7.1\"}")).isTrue();
        assertThat(p.toLowerCase().contains("patient:")).isFalse();
        assertThat(p.toLowerCase().contains("file")).isFalse();
        assertThat(p.contains("Do NOT give treatment recommendations")).isTrue();
        assertThat(ClinicAiRules.labPrompt(null, null, null).contains("Lab source: Unknown")).isTrue();
        assertThat(ClinicAiRules.labPrompt(null, null, null).contains("Collected")).isFalse();
        assertThat(ClinicAiRules.labPrompt(null, null, null).contains("null")).isFalse();
        assertThat(ClinicAiRules.NO_VALUES_TEXT.toLowerCase().contains("pdf")).isFalse();
        assertThat(ClinicAiRules.OFF_MESSAGE.contains("switched off for this practice")).isTrue();
    }

    @Test
    void migration() throws Exception {
        String sql = Files.readString(Path.of("src/main/resources/db/migration/V1498__clinic_ai_settings.sql"));
        assertThat(sql.contains("tenant_id        UUID        PRIMARY KEY")).isTrue();
        assertThat(sql.contains("lab_ai_enabled   BOOLEAN     NOT NULL DEFAULT FALSE")).isTrue();
        assertThat(sql.toUpperCase().contains("INSERT ") || sql.toUpperCase().contains("UPDATE ") || sql.toUpperCase().contains("DROP ")).isFalse();
    }

    @Test
    void labServiceAsksTheSwitchFirstAndSendsNoName() throws Exception {
        String s = strip(read("application/internal/ClinicLabService.java"));
        String m = method(s, "public LabResultResponse interpretWithAi(", "public LabResultResponse markReviewed(");
        assertThat(m.contains("TenantId tenantId, UUID resultId)")).isTrue(); // no patient name parameter
        int off = m.indexOf("if (!aiSettingsService.labAiEnabled(tenantId.getValue())) throw new IllegalStateException(ClinicAiRules.OFF_MESSAGE)");
        int load = m.indexOf("labRepo.findByIdAndTenant");
        int call = m.indexOf("aiInterpretationService.interpret(");
        assertThat(off >= 0 && off < load && load < call).isTrue(); // the switch is checked before anything is read or sent
        assertThat(m.contains("ClinicAiRules.labPrompt(result.getSource(), result.getCollectedAt(), resultsText)")).isTrue();
        assertThat(m.contains("ClinicAiRules.NO_VALUES_TEXT")).isTrue();
        assertThat(m.contains("getPdfFilename")).isFalse();
        assertThat(m.toLowerCase().contains("patient")).isFalse();
        assertThat(m.contains("aiSettingsService.auditInterpreted(tenantId.getValue(), TenantContext.getCurrentUserId(), resultId)")).isTrue();
        assertThat(count(s, "aiInterpretationService.interpret(") == 1).isTrue(); // the provider is reached from one place only
        assertThat(s.contains("private final ClinicAiSettingsService aiSettingsService;")).isTrue();
        String c = strip(read("api/ClinicLabController.java"));
        String ep = method(c, "@PostMapping(\"/results/{id}/interpret-ai\")", "@PostMapping");
        assertThat(ep.contains("@PreAuthorize(\"hasAuthority('CLINIC_RESULT_INTERPRET')\")")).isTrue();
        assertThat(ep.contains("labService.interpretWithAi(TenantContext.getTenantIdAsObject(), id)")).isTrue();
        assertThat(ep.contains("patientFullName)")).isFalse();
    }

    @Test
    void otherCallersOfTheProvider() throws Exception {
        // the provider class is only used by the lab service
        java.util.List<String> users = new java.util.ArrayList<>();
        try (var w = Files.walk(Path.of("src/main/java"))) {
            for (Path f : (Iterable<Path>) w.filter(x -> x.toString().endsWith(".java"))::iterator) {
                if (f.getFileName().toString().equals("ClinicAiInterpretationService.java")) continue;
                if (Files.readString(f).contains("ClinicAiInterpretationService")) users.add(f.getFileName().toString());
            }
        }
        users.remove("ClinicLabService.java");
        users.remove("ClinicDailyCoVideoService.java"); // mentions it in a comment only
        assertThat(users.isEmpty()).isTrue();
        assertThat(strip(read("application/internal/ClinicDailyCoVideoService.java")).contains("ClinicAiInterpretationService")).isFalse();
    }

    @Test
    void settingsServiceAndController() throws Exception {
        String s = strip(read("application/internal/ClinicAiSettingsService.java"));
        assertThat(s.contains("return ai.on(TenantId.of(tenant), ClinicAiInterpretationService.FEATURE);")).isTrue(); // one switch, and no row means off (AiControls)
        String set = method(s, "public Settings setLabAi(", "public void auditInterpreted(");
        assertThat(set.contains("actor == null")).isTrue();
        assertThat(set.contains("ai.turn(TenantId.of(tenant), ClinicAiInterpretationService.FEATURE, enabled, actor, name)")).isTrue();
        assertThat(set.contains("\"CLINIC_LAB_AI_ENABLED\" : \"CLINIC_LAB_AI_DISABLED\"")).isTrue();
        assertThat(s.contains("\"CLINIC_LAB_AI_INTERPRETED\"")).isTrue();
        assertThat(s.contains("'CLINIC_AI'")).isTrue();
        String c = strip(read("api/ClinicAiSettingsController.java"));
        assertThat(c.contains("@RequestMapping(\"/api/v1/clinic/ai-settings\")")).isTrue();
        assertThat(method(c, "@GetMapping", "@PutMapping").contains("@PreAuthorize(\"hasAnyAuthority('CLINIC_ADMIN','CLINIC_RESULT_INTERPRET')\")")).isTrue();
        String put = method(c, "@PutMapping", "}\n}");
        assertThat(put.contains("@PreAuthorize(\"hasAuthority('CLINIC_ADMIN')\")")).isTrue();
        assertThat(put.contains("req.labAiEnabled(), TenantContext.getCurrentUserId()")).isTrue();
        assertThat(put.contains("TenantContext.getTenantIdAsObject().getValue()")).isTrue();
        assertThat(c.contains("@NotNull Boolean labAiEnabled")).isTrue();
    }
}
