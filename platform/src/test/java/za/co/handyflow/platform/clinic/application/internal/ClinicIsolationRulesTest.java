package za.co.handyflow.platform.clinic.application.internal;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Clinic tenant isolation and access-log coverage (0996). Source-text checks: they fail when someone adds a clinic query, SQL statement,
 * repository call or patient-record read that is not tenant-scoped or not logged, unless it is added to the short, explained lists below.
 * They do not replace a run against a real database with two practices in it.
 */
class ClinicIsolationRulesTest {

    private static final Path CLINIC = Path.of("src/main/java/za/co/handyflow/platform/clinic");

    private static List<Path> javaFiles(String sub) throws Exception {
        try (Stream<Path> w = Files.walk(CLINIC.resolve(sub))) { return w.filter(p -> p.toString().endsWith(".java")).sorted().toList(); }
    }
    private static String read(Path p) throws Exception { return Files.readString(p); }
    private static String strip(String src) { return src.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", ""); }
    private static String name(Path p) { return p.getFileName().toString().replace(".java", ""); }

    // ── 1. repository queries ────────────────────────────────────────────────────────────────

    /** Queries that are deliberately not tenant-scoped: shared tariff catalogues, and the two scheduler sweeps that run across all practices. */
    private static final Map<String, String> UNSCOPED_QUERIES = Map.of(
            "ClinicProcedureCatalogueRepository", "shared tariff catalogue, the same for every practice",
            "ClinicMedicationCatalogueRepository", "shared medication catalogue, the same for every practice",
            "ClinicAppointmentRepository#findDueForReminder", "scheduler sweep over all practices; each reminder is then sent for its own appointment",
            "ClinicAppointmentRepository#findUnclosedVisitsBefore", "scheduler sweep over all practices; each visit is then closed on its own",
            "ClinicConsultationRepository#statusesForAppointment", "called with an appointment id the caller has already loaded for the practice");

    @Test
    void everyRepositoryQueryIsScopedToThePractice() throws Exception {
        List<String> bad = new ArrayList<>();
        Pattern q = Pattern.compile("@Query\\((.*?)\\)\\s*\\n\\s*([^;]*?)\\s+(\\w+)\\(", Pattern.DOTALL);
        int seen = 0;
        for (Path f : javaFiles("domain/repository")) {
            String s = strip(read(f)), repo = name(f);
            Matcher m = q.matcher(s);
            while (m.find()) {
                seen++;
                String body = m.group(1), method = m.group(3);
                boolean scoped = Pattern.compile("(?i)tenant_?id\\s*=\\s*(:#\\{#tenantId\\.value\\}|:tenantId|\\?)").matcher(body).find();
                if (scoped) continue;
                boolean ok = UNSCOPED_QUERIES.containsKey(repo) || UNSCOPED_QUERIES.containsKey(repo + "#" + method);
                if (!ok) bad.add(repo + "." + method);
            }
        }
        assertThat(seen > 50).isTrue(); // the scan found the queries
        assertThat(bad.toString()).isEqualTo("[]");
    }

    // ── 2. inherited repository calls that ignore the practice ─────────────────────────────────

    /** file -> how many calls: each loads a row by an id that came from an already practice-scoped row, or is a scheduler job, or checks the practice itself. */
    private static final Map<String, Integer> UNSCOPED_CALLS = Map.of(
            "ClinicStaleVisitSweep", 1,                // scheduler job: id from the sweep query
            "ClinicClaimMoneyService", 1,              // consultation id taken from a practice-scoped claim
            "ClinicAppointmentReminderService", 3,     // scheduler job: ids from the reminder sweep and the appointment's own patient and practitioner
            "ClinicVisitService", 1,                   // practitioner names for ids taken from practice-scoped consultations
            "ClinicDispensingService", 1);             // loads by id, then checks the practice on the next line

    @Test
    void repositoryCallsThatIgnoreThePracticeAreOnTheShortList() throws Exception {
        Pattern p = Pattern.compile("\\b\\w*[rR]epo(?:sitory)?\\.(?:findById|findAllById|getReferenceById|getById|deleteById|existsById)\\(|\\b\\w*[rR]epo(?:sitory)?\\.(?:findAll|count)\\(\\)");
        Map<String, Integer> found = new TreeMap<>();
        for (String sub : new String[]{"api", "application", "config"})
            for (Path f : javaFiles(sub)) {
                Matcher m = p.matcher(strip(read(f)));
                int n = 0; while (m.find()) n++;
                if (n > 0) found.put(name(f), n);
            }
        assertThat(found.toString()).isEqualTo(new TreeMap<>(UNSCOPED_CALLS).toString());
    }

    // ── 3. SQL written by hand ──────────────────────────────────────────────────────────────

    /**
     * file -> number of SQL strings on clinic tables without a tenant column test. These are: the shared clinical content library and growth
     * references (shared across practices and governed), child rows reached from a practice-checked parent id, scheduler jobs, and the public
     * document check by an unguessable code hash. A new one must be added here with its reason.
     */
    private static final Map<String, Integer> UNSCOPED_SQL = Map.ofEntries(
            Map.entry("ClinicAppointmentReminderService", 1), Map.entry("ClinicContentGovernanceService", 5), Map.entry("ClinicDashboardService", 1),
            Map.entry("ClinicGrowthService", 7), Map.entry("ClinicIssuedDocumentService", 1), Map.entry("ClinicLetterheadService", 1),
            Map.entry("ClinicPatientMergeService", 1), Map.entry("ClinicPatientNoteService", 1), Map.entry("ClinicQuestionAuthoringService", 10),
            Map.entry("ClinicQuestionLibraryService", 4), Map.entry("ClinicVisitMappingService", 1), Map.entry("ClinicVisitStageService", 1));

    /** The string literals of a source file, with "a" + "b" joined and text blocks kept whole. */
    private static List<String> literals(String s) {
        List<String> out = new ArrayList<>();
        Matcher m = Pattern.compile("\"\"\"(.*?)\"\"\"|\"((?:[^\"\\\\\\n]|\\\\.)*)\"((?:\\s*\\+\\s*\"(?:[^\"\\\\\\n]|\\\\.)*\")*)", Pattern.DOTALL).matcher(s);
        while (m.find()) {
            if (m.group(1) != null) { out.add(m.group(1)); continue; }
            StringBuilder t = new StringBuilder(m.group(2));
            Matcher j = Pattern.compile("\\+\\s*\"((?:[^\"\\\\\\n]|\\\\.)*)\"").matcher(m.group(3) == null ? "" : m.group(3));
            while (j.find()) t.append(j.group(1));
            out.add(t.toString());
        }
        return out;
    }

    @Test
    void handWrittenSqlOnClinicTablesCarriesThePractice() throws Exception {
        Pattern table = Pattern.compile("\\b(FROM|UPDATE|INTO|JOIN)\\s+clinic_\\w+", Pattern.CASE_INSENSITIVE);
        Map<String, Integer> found = new TreeMap<>();
        int tenantScoped = 0;
        for (Path f : javaFiles("application")) {
            int n = 0;
            for (String lit : literals(strip(read(f)))) {
                if (!table.matcher(lit).find()) continue;
                if (lit.toLowerCase().contains("tenant_id")) tenantScoped++; else n++;
            }
            if (n > 0) found.put(name(f), n);
        }
        assertThat(tenantScoped > 100).isTrue(); // the scan found the scoped statements
        assertThat(found.toString()).isEqualTo(new TreeMap<>(UNSCOPED_SQL).toString());
    }

    // ── 4. every endpoint needs a permission ───────────────────────────────────────────────

    /** The one public clinic endpoint: checking a printed document's verification code. */
    private static final String PUBLIC_ENDPOINT_FILE = "ClinicDocumentVerificationController";

    private record Endpoint(String file, String verb, String path, boolean guarded) {}

    private static List<Endpoint> endpoints() throws Exception {
        List<Endpoint> out = new ArrayList<>();
        for (Path f : javaFiles("api")) {
            String s = strip(read(f));
            int cls = s.indexOf("public class");
            if (cls < 0) continue;
            Matcher b = Pattern.compile("@RequestMapping\\(\"([^\"]*)\"\\)").matcher(s.substring(0, cls));
            String base = b.find() ? b.group(1) : "";
            boolean classGuard = s.substring(0, cls).contains("@PreAuthorize");
            Matcher h = Pattern.compile("\\n[ \\t]*public\\s+[^\\n]*\\(").matcher(s);
            int prevEnd = cls;
            while (h.find()) {
                if (h.start() < cls) continue;
                String region = s.substring(prevEnd, h.start());
                prevEnd = s.indexOf('\n', h.end()) < 0 ? h.end() : s.indexOf('\n', h.end());
                Matcher v = Pattern.compile("@(Get|Post|Put|Delete|Patch)Mapping(?:\\(\\s*(?:value\\s*=\\s*)?\"([^\"]*)\"[^\\n]*\\))?").matcher(region);
                if (!v.find()) continue;
                out.add(new Endpoint(name(f), v.group(1).toUpperCase(), base + (v.group(2) == null ? "" : v.group(2)), classGuard || region.contains("@PreAuthorize")));
            }
        }
        return out;
    }

    @Test
    void everyClinicEndpointNeedsAPermissionExceptTheDocumentCheck() throws Exception {
        List<Endpoint> all = endpoints();
        assertThat(all.size() > 200).isTrue();
        List<String> open = new ArrayList<>();
        for (Endpoint e : all) if (!e.guarded()) open.add(e.file() + " " + e.verb() + " " + e.path());
        assertThat(open.toString().startsWith("[" + PUBLIC_ENDPOINT_FILE + " POST ") && open.size() == 1).isTrue();
    }

    // ── 5. access-log coverage ────────────────────────────────────────────────────────────

    /** Reads of a single record that name an id in the path but are not patient-record reads, with the reason each is not in the access log. */
    private static final Map<String, String> GETS_NOT_LOGGED = Map.ofEntries(
            Map.entry("/api/v1/clinic/letter-templates/{id}/render", "logged by its query (patientId or consultationId) through classifyAll; without them it holds no patient data"),
            Map.entry("/api/v1/clinic/letterheads/{id}/logo", "the practice's logo"),
            Map.entry("/api/v1/clinic/question-groups/{code}", "clinical question library content"),
            Map.entry("/api/v1/clinic/question-groups/{groupId}/definition", "clinical question library content"),
            Map.entry("/api/v1/clinic/visit-types/{visitType}/groups", "visit set-up content"),
            Map.entry("/api/v1/clinic/visit-types/{visitType}/stages", "visit set-up content"),
            Map.entry("/api/v1/clinic/practitioners/{practitionerId}/time-off", "a practitioner's diary, no patient"),
            Map.entry("/api/v1/clinic/practitioners/{practitionerId}/working-hours", "a practitioner's diary, no patient"),
            Map.entry("/api/v1/clinic/reports/{key}", "practice totals only, never a patient or a record (patch 1003)"),
            Map.entry("/api/v1/clinic/reports/{key}/csv", "practice totals only, never a patient or a record (patch 1003)"));

    private static List<Pattern> loggedPatterns() throws Exception {
        String s = strip(read(CLINIC.resolve("application/internal/ClinicAccessLogService.java")));
        List<Pattern> out = new ArrayList<>();
        Matcher m = Pattern.compile("Pattern\\.compile\\(\"([^\"]+)\" \\+ UUID_RE\\)").matcher(s);
        while (m.find()) out.add(Pattern.compile(m.group(1) + "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"));
        return out;
    }

    @Test
    void everyRecordReadByIdIsLoggedOrOnTheExplainedList() throws Exception {
        List<Pattern> logged = loggedPatterns();
        assertThat(logged.size() == 6).isTrue(); // patients, lab results, consultations, appointments, prescriptions, claims
        String id = "9ecb3dc7-75d4-4e56-b0a2-c95d3c7c584f";
        TreeSet<String> notLogged = new TreeSet<>();
        for (Endpoint e : endpoints()) {
            if (!e.verb().equals("GET") || !e.path().contains("{")) continue;
            String concrete = e.path().replaceAll("\\{[^}]*\\}", id);
            boolean hit = logged.stream().anyMatch(p -> p.matcher(concrete).find());
            if (!hit) notLogged.add(e.path());
        }
        assertThat(notLogged.toString()).isEqualTo(new TreeSet<>(GETS_NOT_LOGGED.keySet()).toString());
    }

    @Test
    void theLogIsWiredToEveryClinicGetAndSkipsOnlyItself() throws Exception {
        String s = strip(read(CLINIC.resolve("config/ClinicModuleGuardConfig.java")));
        assertThat(s.contains("!\"GET\".equalsIgnoreCase(request.getMethod()) || response.getStatus() >= 400")).isTrue();
        assertThat(s.contains("path.contains(\"/access-log\")")).isTrue();
        assertThat(s.contains("ClinicAccessLogService.classifyAll(path, request.getQueryString())")).isTrue();
        assertThat(s.contains("for (ClinicAccessLogService.Target t : targets)")).isTrue(); // every record the read opened
        assertThat(s.split("\\.addPathPatterns\\(\"/api/v1/clinic/\\*\\*\"\\)", -1).length - 1 == 2).isTrue(); // the module guard and the log
        String svc = strip(read(CLINIC.resolve("application/internal/ClinicAccessLogService.java")));
        assertThat(svc.contains("INSERT INTO clinic_access_log")).isTrue();
        assertThat(svc.contains("WHERE l.tenant_id = ?")).isTrue(); // the log is read back per practice
        assertThat(svc.contains("catch (RuntimeException e)")).isTrue(); // a log failure never blocks care
    }
}
