package za.co.handyflow.platform.shared;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * With two servers every {@code @Scheduled} method starts twice. This reads the source and fails for a job that does not take a {@link SchedulerLease},
 * unless it says with {@link EveryServer} why each server must do it. It also keeps the lease outside the transaction: a lease that is taken inside
 * one is seen by the other server only when the work is done, which is too late.
 */
class ScheduledJobLeaseTest {

    private static final Path MAIN = Path.of("src/main/java/za/co/handyflow/platform");
    private static final Pattern SCHEDULED = Pattern.compile("\\n[ \\t]*@Scheduled\\s*\\(");
    /** The lease itself, and the module helpers that pass it on. */
    private static final Pattern TAKES = Pattern.compile("(?:SchedulerLease\\.run(?:InTransaction)?|runExclusively|SchedulerRuns\\.run|FuelSchedulerLock\\.run|SecurityJobRunner\\.exclusively)\\(");
    private static final Pattern NAME = Pattern.compile(TAKES.pattern() + "(?:[\\w.]+,\\s*){0,2}\"([^\"]+)\"");
    private static final Pattern CALL = Pattern.compile("(?<![.\\w])(\\w+)\\s*\\(|this::(\\w+)");

    record Job(String where, String header, String body, String source) {}

    @Test void everyScheduledJobTakesALease() throws IOException {
        List<String> without = new ArrayList<>();
        List<Job> jobs = jobs();
        for (Job j : jobs) if (!j.header().contains("EveryServer(") && !takesLease(j.body(), j.source(), new HashSet<>())) without.add(j.where());
        assertTrue(jobs.size() > 200, "the scan should find the jobs, found " + jobs.size());
        assertEquals(List.of(), without, "Wrap these in SchedulerLease.run(lease, name, atMost, work)");
    }

    @Test void theLeaseIsTakenBeforeTheTransactionBegins() throws IOException {
        List<String> wrong = new ArrayList<>();
        for (Job j : jobs()) {
            boolean onClass = j.source().substring(0, classStart(j.source())).contains("\n@Transactional");
            if (!j.header().contains("EveryServer(") && (onClass || j.header().contains("@Transactional"))) wrong.add(j.where());
        }
        assertEquals(List.of(), wrong, "Use SchedulerLease.runInTransaction instead of @Transactional on the job");
    }

    @Test void noTwoJobsShareAName() throws IOException {
        Map<String, String> first = new HashMap<>();
        List<String> twice = new ArrayList<>();
        for (Path p : sources()) {
            Matcher m = NAME.matcher(strip(Files.readString(p)));
            while (m.find()) {
                String before = first.putIfAbsent(m.group(1), p.getFileName().toString());
                if (before != null) twice.add(m.group(1) + " in " + before + " and " + p.getFileName());
            }
        }
        assertEquals(List.of(), twice);
    }

    /** Looking across companies is for named jobs only, and somebody has to have thought about each name. */
    @Test void everyOtherCrossCompanyJobIsOnTheList() throws IOException {
        Set<String> found = new java.util.TreeSet<>();
        for (Path p : sources()) {
            if (p.endsWith("shared/TenantSession.java") || p.endsWith("shared/SchedulerLease.java")) continue;
            Matcher m = Pattern.compile("TenantSession\\.system\\w*\\(([^,)]*)").matcher(strip(Files.readString(p)));
            while (m.find()) found.add(m.group(1).replace("\"", ""));
        }
        List<String> listed = Files.readAllLines(Path.of("src/test/resources/security/cross-company-jobs.txt")).stream()
                .filter(l -> !l.isBlank() && !l.startsWith("#")).map(l -> l.split("\\s+")[0]).sorted().toList();
        assertEquals(listed, List.copyOf(found));
    }

    // ── reading the source ────────────────────────────────────────────────────

    private static boolean takesLease(String body, String source, Set<String> seen) {
        if (TAKES.matcher(body).find()) return true;
        Matcher call = CALL.matcher(body);
        while (call.find()) {
            String name = call.group(1) != null ? call.group(1) : call.group(2);
            if (!seen.add(name)) continue;
            Matcher def = Pattern.compile("\\n[ \\t]*(?:(?:public|private|protected|static|final)\\s+)*[\\w<>\\[\\], ?]+\\s" + name + "\\s*\\([^)]*\\)\\s*\\{").matcher(source);
            while (def.find()) if (takesLease(source.substring(def.end() - 1, end(source, def.end() - 1)), source, seen)) return true;
        }
        return false;
    }

    private static List<Job> jobs() throws IOException {
        List<Job> out = new ArrayList<>();
        for (Path p : sources()) {
            String s = strip(Files.readString(p));
            Matcher m = SCHEDULED.matcher(s);
            while (m.find()) {
                int open = s.indexOf('{', close(s, m.end() - 1));
                int from = Math.max(s.lastIndexOf(";\n", m.start()), s.lastIndexOf("}\n", m.start()));
                out.add(new Job(p.getFileName() + " " + s.substring(close(s, m.end() - 1) + 1, open).trim().replaceAll("\\s+", " "), s.substring(Math.max(from, 0), open), s.substring(open, end(s, open)), s));
            }
        }
        return out;
    }

    private static int classStart(String s) {
        Matcher m = Pattern.compile("\\n(?:public |final |abstract )*class ").matcher(s);
        return m.find() ? m.end() : 0;
    }

    private static List<Path> sources() throws IOException {
        try (Stream<Path> all = Files.walk(MAIN)) { return all.filter(p -> p.toString().endsWith(".java")).sorted().toList(); }
    }

    /** Without comments, and with braces and brackets taken out of text, so that they can be counted. */
    private static String strip(String s) {
        String code = Pattern.compile("\"\"\".*?\"\"\"|\"(?:[^\"\\\\\\n]|\\\\.)*\"|'(?:[^'\\\\\\n]|\\\\.)+'|//[^\\n]*|/\\*.*?\\*/", Pattern.DOTALL).matcher(s)
                .replaceAll(r -> Matcher.quoteReplacement(r.group().startsWith("/") ? "" : r.group().replaceAll("[{}()]", "_")));
        return code.replace("\r", "");
    }

    private static int close(String s, int open) { return until(s, open, '(', ')'); }

    private static int end(String s, int open) { return until(s, open, '{', '}') + 1; }

    private static int until(String s, int at, char open, char close) {
        int depth = 0;
        for (int i = at; i < s.length(); i++) {
            if (s.charAt(i) == open) depth++;
            else if (s.charAt(i) == close && --depth == 0) return i;
        }
        throw new IllegalStateException("not closed: " + s.substring(at, Math.min(at + 80, s.length())));
    }
}
