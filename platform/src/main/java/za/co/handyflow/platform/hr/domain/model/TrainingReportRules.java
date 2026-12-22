package za.co.handyflow.platform.hr.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * A worksheet to work from when completing the annual training report (and next year's workplace skills plan): who took part in training in a period, by
 * occupational level, gender and race, with the hours and the cost recorded in Training. It is not a form, and it says nothing about what a company may claim.
 * Cost is only what was recorded as session costs, shared equally between the people who took part in that session; a course's list price is never used.
 * Hours are the course's recorded duration. The level, gender and race are as HR holds them today. Pure.
 */
public final class TrainingReportRules {

    private TrainingReportRules() {}

    /** One person on one session. {@code sessionCost} null means no cost was recorded; {@code sessionParticipants} is everyone counted on the session. */
    public record Entry(UUID employeeId, String employeeNumber, String name, EquityRules.Person person, String courseCode, String courseTitle,
                        LocalDate on, BigDecimal hours, BigDecimal sessionCost, int sessionParticipants, String status) {}

    public record Line(String employeeNumber, String name, String level, String gender, String race, String courseCode, String courseTitle,
                       LocalDate on, BigDecimal hours, BigDecimal cost, String status) {}

    public record LevelTotal(String level, String label, int people, int events, BigDecimal hours, BigDecimal cost) {}

    public record CourseTotal(String courseCode, String courseTitle, int people, BigDecimal hours, BigDecimal cost) {}

    public record Result(List<Line> lines, List<EquityRules.Row> peopleGrid, List<EquityRules.Row> eventsGrid, List<LevelTotal> levels, List<CourseTotal> courses,
                         int people, int events, BigDecimal totalHours, BigDecimal totalCost, int withoutHours, int withoutCost) {}

    public static final String NO_HOURS = "No duration recorded on the course";
    public static final String NO_COST = "No cost recorded on the session";

    private static BigDecimal money(BigDecimal v) { return (v == null ? BigDecimal.ZERO : v).setScale(2, RoundingMode.HALF_UP); }

    /** Each person's share of what the session cost, or null when none was recorded. */
    static BigDecimal share(BigDecimal sessionCost, int participants) {
        if (sessionCost == null || participants < 1) return null;
        return sessionCost.divide(BigDecimal.valueOf(participants), 2, RoundingMode.HALF_UP);
    }

    public static Result build(List<Entry> entries) {
        List<Line> lines = new ArrayList<>();
        List<EquityRules.Person> events = new ArrayList<>(), distinct = new ArrayList<>();
        Set<UUID> seen = new LinkedHashSet<>();
        Map<String, int[]> levelCount = new LinkedHashMap<>();
        Map<String, Set<UUID>> levelPeople = new LinkedHashMap<>();
        Map<String, BigDecimal[]> levelSums = new LinkedHashMap<>();
        Map<String, Set<UUID>> coursePeople = new LinkedHashMap<>();
        Map<String, BigDecimal[]> courseSums = new LinkedHashMap<>();
        Map<String, String> courseTitles = new LinkedHashMap<>();
        BigDecimal hours = BigDecimal.ZERO, cost = BigDecimal.ZERO;
        int noHours = 0, noCost = 0;
        for (Entry e : entries) {
            BigDecimal h = e.hours() == null ? null : e.hours().setScale(2, RoundingMode.HALF_UP);
            BigDecimal c = share(e.sessionCost(), e.sessionParticipants());
            if (h == null) noHours++;
            if (c == null) noCost++;
            String level = e.person().level() != null && EquityRules.LEVELS.containsKey(e.person().level()) ? e.person().level() : EquityRules.NOT_SET;
            lines.add(new Line(e.employeeNumber(), e.name(), level, e.person().gender(), e.person().race(), e.courseCode(), e.courseTitle(), e.on(), h, c, e.status()));
            events.add(e.person());
            if (seen.add(e.employeeId())) distinct.add(e.person());
            levelCount.computeIfAbsent(level, k -> new int[1])[0]++;
            levelPeople.computeIfAbsent(level, k -> new LinkedHashSet<>()).add(e.employeeId());
            BigDecimal[] ls = levelSums.computeIfAbsent(level, k -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
            BigDecimal[] cs = courseSums.computeIfAbsent(e.courseCode(), k -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
            courseTitles.putIfAbsent(e.courseCode(), e.courseTitle());
            coursePeople.computeIfAbsent(e.courseCode(), k -> new LinkedHashSet<>()).add(e.employeeId());
            if (h != null) { ls[0] = ls[0].add(h); cs[0] = cs[0].add(h); hours = hours.add(h); }
            if (c != null) { ls[1] = ls[1].add(c); cs[1] = cs[1].add(c); cost = cost.add(c); }
        }
        List<LevelTotal> levels = new ArrayList<>();
        List<String> order = new ArrayList<>(EquityRules.LEVELS.keySet());
        order.add(EquityRules.NOT_SET);
        for (String l : order) {
            if (!levelCount.containsKey(l)) continue;
            BigDecimal[] s = levelSums.get(l);
            levels.add(new LevelTotal(l, EquityRules.NOT_SET.equals(l) ? "No level set yet" : EquityRules.LEVELS.get(l), levelPeople.get(l).size(), levelCount.get(l)[0], money(s[0]), money(s[1])));
        }
        List<CourseTotal> courses = new ArrayList<>();
        for (var k : courseSums.keySet()) courses.add(new CourseTotal(k, courseTitles.get(k), coursePeople.get(k).size(), money(courseSums.get(k)[0]), money(courseSums.get(k)[1])));
        return new Result(lines, EquityRules.profile(distinct), EquityRules.profile(events), levels, courses, seen.size(), entries.size(), money(hours), money(cost), noHours, noCost);
    }

    /** Byte order mark first for Excel; text that starts like a formula is neutralised. Holds gender and race, so it is only for people who may see sensitive records. */
    public static String csv(Result r, LocalDate from, LocalDate to) {
        StringBuilder sb = new StringBuilder("﻿");
        sb.append("Employee number,Name,Occupational level,Gender,Race,Course code,Course,Date,Hours,Cost share,Result\r\n");
        for (Line l : r.lines()) {
            sb.append(PayrollPaymentRules.cell(l.employeeNumber())).append(',').append(PayrollPaymentRules.cell(l.name())).append(',')
              .append(PayrollPaymentRules.cell(EquityRules.NOT_SET.equals(l.level()) ? "" : EquityRules.LEVELS.get(l.level()))).append(',')
              .append(PayrollPaymentRules.cell(l.gender())).append(',').append(PayrollPaymentRules.cell(l.race())).append(',')
              .append(PayrollPaymentRules.cell(l.courseCode())).append(',').append(PayrollPaymentRules.cell(l.courseTitle())).append(',').append(l.on()).append(',')
              .append(l.hours() == null ? "" : l.hours().toPlainString()).append(',').append(l.cost() == null ? "" : l.cost().toPlainString()).append(',')
              .append(PayrollPaymentRules.cell(l.status())).append("\r\n");
        }
        sb.append("Total ").append(from).append(" to ").append(to).append(",").append(r.people()).append(" people,,,,,,").append(r.events()).append(" sessions,")
          .append(r.totalHours().toPlainString()).append(',').append(r.totalCost().toPlainString()).append(",\r\n");
        return sb.toString();
    }

    public static String filename(LocalDate from, LocalDate to) { return "Training-report-" + from + "-to-" + to + ".csv"; }
}
