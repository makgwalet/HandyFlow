package za.co.handyflow.platform.recruitmentagency.domain.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the text of a CV and suggests values for a candidate's details. Plain pattern rules, no outside service, so a CV never leaves
 * the platform. It only suggests: a person looks at each value before it is saved, and a field it cannot read is left empty rather
 * than guessed. It never looks for ID numbers, age, race, gender or marital status.
 */
public final class RecAgencyCvReader {
    private RecAgencyCvReader() {}

    public static final int MAX_SKILLS = 25;
    private static final int MAX_LINES = 400;

    /** What was found. Any field can be null (or empty for skills). */
    public record Suggestions(String fullName, String email, String phone, String linkedinUrl, String city, String province,
                              String highestQualification, Integer yearsExperience, String currentTitle, String currentEmployer,
                              List<String> skills) {
        public boolean isEmpty() {
            return fullName == null && email == null && phone == null && linkedinUrl == null && city == null && province == null
                    && highestQualification == null && yearsExperience == null && currentTitle == null && currentEmployer == null
                    && skills.isEmpty();
        }
    }

    private static final Pattern EMAIL = Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");
    private static final Pattern PHONE = Pattern.compile("(?<![\\d])(?:\\+27|0027|0)[\\s.-]?\\(?\\d{2}\\)?[\\s.-]?\\d{3}[\\s.-]?\\d{4}(?![\\d])");
    private static final Pattern LINKEDIN = Pattern.compile("(?:https?://)?(?:[a-z]{2,3}\\.)?linkedin\\.com/in/[A-Za-z0-9_%-]+/?", Pattern.CASE_INSENSITIVE);
    private static final Pattern YEARS = Pattern.compile("(\\d{1,2})\\s?\\+?\\s?(?:years|yrs)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern NOT_A_NAME = Pattern.compile(
            "curriculum|vitae|\\bcv\\b|resume|résumé|profile|page|contact|address|personal|details|summary|objective|\\d|@");
    private static final Pattern SKILL_HEADING = Pattern.compile(
            "^(?:key |core |technical |professional |computer |relevant )?(?:skills|competenc(?:y|ies)|technologies|expertise)(?: and (?:tools|abilities))?\\s*:?$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern ANY_HEADING = Pattern.compile(
            "^(?:work )?(?:experience|employment(?: history)?|education|qualifications?|references?|languages|interests|hobbies|achievements|projects|"
                    + "career history|personal (?:details|information)|declaration|profile|summary|objective)\\s*:?$", Pattern.CASE_INSENSITIVE);

    /** Skills worth spotting anywhere in the text. Short and unambiguous; the CV's own skills list adds the rest. */
    private static final List<String> VOCABULARY = List.of(
            "Java", "JavaScript", "TypeScript", "Python", "C#", "C++", "PHP", "SQL", "PostgreSQL", "MySQL", "React", "Angular", "Node.js",
            "Spring Boot", "Docker", "Kubernetes", "AWS", "Azure", "Git", "Excel", "Word", "PowerPoint", "Power BI", "QuickBooks", "Pastel",
            "Sage", "SAP", "Payroll", "Bookkeeping", "Accounting", "Auditing", "Budgeting", "Customer Service", "Sales", "Marketing",
            "Project Management", "Recruitment", "Negotiation", "Forklift", "Welding", "Plumbing", "Electrical", "Code 14", "PrDP",
            "First Aid", "Stock Control", "Logistics", "Administration", "Reception", "Data Capture", "Scrum", "Agile");

    private static final Map<String, String> CITY_PROVINCE = Map.ofEntries(
            Map.entry("johannesburg", "Gauteng"), Map.entry("sandton", "Gauteng"), Map.entry("pretoria", "Gauteng"),
            Map.entry("centurion", "Gauteng"), Map.entry("midrand", "Gauteng"), Map.entry("roodepoort", "Gauteng"),
            Map.entry("benoni", "Gauteng"), Map.entry("boksburg", "Gauteng"), Map.entry("germiston", "Gauteng"),
            Map.entry("cape town", "Western Cape"), Map.entry("stellenbosch", "Western Cape"), Map.entry("paarl", "Western Cape"),
            Map.entry("george", "Western Cape"), Map.entry("durban", "KwaZulu-Natal"), Map.entry("pietermaritzburg", "KwaZulu-Natal"),
            Map.entry("richards bay", "KwaZulu-Natal"), Map.entry("gqeberha", "Eastern Cape"), Map.entry("port elizabeth", "Eastern Cape"),
            Map.entry("east london", "Eastern Cape"), Map.entry("bloemfontein", "Free State"), Map.entry("polokwane", "Limpopo"),
            Map.entry("nelspruit", "Mpumalanga"), Map.entry("mbombela", "Mpumalanga"), Map.entry("witbank", "Mpumalanga"),
            Map.entry("emalahleni", "Mpumalanga"), Map.entry("rustenburg", "North West"), Map.entry("mahikeng", "North West"),
            Map.entry("kimberley", "Northern Cape"), Map.entry("upington", "Northern Cape"));

    public static Suggestions read(String text) {
        if (text == null || text.isBlank()) return new Suggestions(null, null, null, null, null, null, null, null, null, null, List.of());
        List<String> lines = lines(text);
        String email = first(EMAIL, text);
        String phone = first(PHONE, text);
        String linkedin = first(LINKEDIN, text);
        if (linkedin != null && !linkedin.toLowerCase(Locale.ROOT).startsWith("http")) linkedin = "https://" + linkedin;
        if (linkedin != null) linkedin = linkedin.replaceAll("/$", "");
        String[] where = place(lines);
        String[] job = job(lines);
        return new Suggestions(name(lines), email, phone == null ? null : phone.trim(), linkedin, where[0], where[1],
                qualification(lines), years(lines), job[0], job[1], skills(lines, text));
    }

    // ── Pieces ───────────────────────────────────────────────────────────────

    static List<String> lines(String text) {
        List<String> out = new ArrayList<>();
        for (String raw : text.replace('\r', '\n').split("\n")) {
            String l = raw.replace(' ', ' ').replaceAll("[\\t ]+", " ").trim();
            if (!l.isEmpty()) out.add(l);
            if (out.size() >= MAX_LINES) break;
        }
        return out;
    }

    private static String first(Pattern p, String text) {
        Matcher m = p.matcher(text);
        return m.find() ? m.group() : null;
    }

    /** The first short line near the top that looks like a person's name: two to four words, letters only. */
    static String name(List<String> lines) {
        for (int i = 0; i < Math.min(6, lines.size()); i++) {
            String l = lines.get(i);
            if (l.length() > 50 || RecAgencyQualifications.level(l) > 0 || NOT_A_NAME.matcher(l.toLowerCase(Locale.ROOT)).find()) continue;
            String[] words = l.split(" ");
            if (words.length < 2 || words.length > 4) continue;
            boolean ok = true;
            for (String w : words) if (!w.matches("[\\p{L}][\\p{L}'’.-]*")) { ok = false; break; }
            if (!ok) continue;
            StringBuilder sb = new StringBuilder();
            for (String w : words) {
                if (sb.length() > 0) sb.append(' ');
                // an all-capitals name is tidied; a mixed-case one is left as written
                sb.append(w.equals(w.toUpperCase(Locale.ROOT)) && w.length() > 1 ? w.charAt(0) + w.substring(1).toLowerCase(Locale.ROOT) : w);
            }
            return sb.toString();
        }
        return null;
    }

    /** City and province from the top of the CV, where the address usually is. The first one mentioned wins. Either can be null. */
    static String[] place(List<String> lines) {
        String head = String.join(" | ", lines.subList(0, Math.min(15, lines.size()))).toLowerCase(Locale.ROOT).replace('-', ' ');
        String province = null;
        int provinceAt = Integer.MAX_VALUE;
        for (String p : RecCandidatePortalRules.PROVINCES) {
            Matcher m = Pattern.compile("\\b" + Pattern.quote(p.toLowerCase(Locale.ROOT).replace('-', ' ')) + "\\b").matcher(head);
            if (m.find() && m.start() < provinceAt) { province = p; provinceAt = m.start(); }
        }
        String city = null;
        String cityProvince = null;
        int cityAt = Integer.MAX_VALUE;
        for (Map.Entry<String, String> e : CITY_PROVINCE.entrySet()) {
            Matcher m = Pattern.compile("\\b" + e.getKey() + "\\b").matcher(head);
            if (m.find() && m.start() < cityAt) { city = titleCase(e.getKey()); cityProvince = e.getValue(); cityAt = m.start(); }
        }
        if (province == null) province = cityProvince;
        return new String[] { city, province };
    }

    private static String titleCase(String s) {
        StringBuilder sb = new StringBuilder();
        for (String w : s.split(" ")) {
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        }
        return sb.toString();
    }

    /** The highest qualification named on a short line; ties go to the line met first. */
    static String qualification(List<String> lines) {
        int best = 0;
        String bestLine = null;
        for (String l : lines) {
            if (l.length() > 120) continue;
            int lv = RecAgencyQualifications.level(l);
            // a bare "certificate" or "course" in a work line is too weak to suggest, so level 2 needs a short line
            if (lv > best && (lv > 2 || l.length() <= 80)) { best = lv; bestLine = l; }
        }
        if (bestLine == null) return null;
        String tidy = bestLine.replaceAll("^[•·▪*\\-–]\\s*", "").trim();
        return tidy.length() > 100 ? tidy.substring(0, 100).trim() : tidy;
    }

    /** The largest "N years" figure found on a line that talks about experience, so "5 years at X" on its own is not taken. */
    static Integer years(List<String> lines) {
        int best = -1;
        for (String l : lines) {
            if (!l.toLowerCase(Locale.ROOT).contains("experience")) continue;
            Matcher m = YEARS.matcher(l);
            while (m.find()) {
                int n = Integer.parseInt(m.group(1));
                if (n >= 1 && n <= 50) best = Math.max(best, n);
            }
        }
        return best < 0 ? null : best;
    }

    private static final Pattern EXPERIENCE_HEADING = Pattern.compile(
            "^(?:(?:work|professional|relevant|employment|career) (?:experience|history)|experience|employment|work history)\\s*:?$", Pattern.CASE_INSENSITIVE);
    private static final Pattern DATE_RANGE = Pattern.compile(
            "(?:[A-Za-z]{3,9}\\.?\\s+)?(?:19|20)\\d{2}\\s*(?:[-–—]|\\bto\\b)\\s*(?:(?:[A-Za-z]{3,9}\\.?\\s+)?(?:19|20)\\d{2}|present|current|date|now)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern TITLE_WORD = Pattern.compile(
            "\\b(manager|accountant|officer|engineer|developer|clerk|assistant|administrator|consultant|driver|technician|supervisor|analyst|controller|"
                    + "director|coordinator|specialist|bookkeeper|receptionist|operator|artisan|intern|representative|executive|sales|teacher|nurse|"
                    + "cashier|secretary|buyer|planner|foreman|electrician|plumber|welder|mechanic|designer|architect|lead|head|auditor|recruiter|"
                    + "agent|attendant|packer|handyman|cleaner|guard|trainee|learner|apprentice|owner|partner|associate|practitioner)\\b",
            Pattern.CASE_INSENSITIVE);

    /**
     * The most recent job: the first dated entry under the experience heading. Reads "Title, Employer, 2016 - 2024", "Employer | Title | Jan 2016 -
     * Present", "Title at Employer (2019-2023)" and the layout where the title and employer sit on their own lines next to a dates line.
     * Returns {title, employer}, either can be null when it cannot be told which is which.
     */
    static String[] job(List<String> lines) {
        int h = -1;
        for (int i = 0; i < lines.size(); i++) if (EXPERIENCE_HEADING.matcher(lines.get(i)).matches()) { h = i; break; }
        if (h < 0) return new String[] { null, null };
        for (int i = h + 1; i < Math.min(lines.size(), h + 13); i++) {
            Matcher m = DATE_RANGE.matcher(lines.get(i));
            if (!m.find()) continue;
            String rest = (lines.get(i).substring(0, m.start()) + " " + lines.get(i).substring(m.end())).replaceAll("[()\\[\\]]", " ").trim();
            rest = rest.replaceAll("^[\\s,|–—•·▪*-]+|[\\s,|–—-]+$", "");
            if (rest.length() >= 3) return pair(splitJob(rest));
            // a line of dates only: the title and employer are the two lines above it, or the two below when there is nothing above
            List<String> two = new ArrayList<>();
            if (i - 2 > h && !ANY_HEADING.matcher(lines.get(i - 2)).matches()) { two.add(lines.get(i - 2)); two.add(lines.get(i - 1)); }
            else if (i + 2 < lines.size()) { two.add(lines.get(i + 1)); two.add(lines.get(i + 2)); }
            return pair(two);
        }
        return new String[] { null, null };
    }

    private static List<String> splitJob(String s) {
        List<String> parts = new ArrayList<>();
        for (String p : s.split("\\s+at\\s+|@|\\s[-–—]\\s|,|\\|")) {
            String t = p.trim().replaceAll("^[•·▪*-]\\s*", "");
            if (!t.isEmpty()) parts.add(t);
            if (parts.size() == 2) break;
        }
        return parts;
    }

    /** Decides which of up to two parts is the job title, by the job-title words it contains. */
    private static String[] pair(List<String> parts) {
        String a = parts.size() > 0 ? clip(parts.get(0)) : null, b = parts.size() > 1 ? clip(parts.get(1)) : null;
        boolean ta = a != null && TITLE_WORD.matcher(a).find(), tb = b != null && TITLE_WORD.matcher(b).find();
        if (b == null) return ta ? new String[] { a, null } : new String[] { null, null };
        if (ta && !tb) return new String[] { a, b };
        if (tb && !ta) return new String[] { b, a };
        return new String[] { null, null }; // both or neither look like a title: better empty than wrong
    }

    private static String clip(String s) {
        return s.length() > 100 ? s.substring(0, 100).trim() : s;
    }

    static List<String> skills(List<String> lines, String text) {
        List<String> found = new ArrayList<>();
        // the CV's own skills list first
        for (int i = 0; i < lines.size(); i++) {
            if (!SKILL_HEADING.matcher(lines.get(i)).matches() && !startsWithHeading(lines.get(i))) continue;
            String rest = lines.get(i).contains(":") ? lines.get(i).substring(lines.get(i).indexOf(':') + 1) : "";
            addItems(found, rest);
            for (int j = i + 1; j < Math.min(lines.size(), i + 13); j++) {
                String l = lines.get(j);
                if (ANY_HEADING.matcher(l).matches()) break;
                addItems(found, l);
            }
        }
        // then well-known names anywhere in the text
        String lower = text.toLowerCase(Locale.ROOT);
        for (String v : VOCABULARY) {
            if (found.size() >= MAX_SKILLS) break;
            Pattern p = Pattern.compile("(?<![\\p{L}\\d])" + Pattern.quote(v.toLowerCase(Locale.ROOT)) + "(?![\\p{L}\\d])");
            if (p.matcher(lower).find()) addSkill(found, v);
        }
        return found.size() > MAX_SKILLS ? new ArrayList<>(found.subList(0, MAX_SKILLS)) : found;
    }

    private static boolean startsWithHeading(String line) {
        int c = line.indexOf(':');
        return c > 0 && c < 30 && SKILL_HEADING.matcher(line.substring(0, c + 1)).matches();
    }

    private static void addItems(List<String> found, String line) {
        for (String part : line.split("[,;|•·▪●*]|\\s[-–]\\s")) {
            String s = part.trim().replaceAll("^[-–:]+\\s*", "").replaceAll("[.:]+$", "").trim();
            if (s.isEmpty() || s.length() > RecAgencySkills.MAX_TAG_LENGTH || s.split(" ").length > 4) continue;
            if (s.matches(".*\\d{4}.*") || s.contains("@")) continue;
            addSkill(found, s);
            if (found.size() >= MAX_SKILLS) return;
        }
    }

    private static void addSkill(List<String> found, String skill) {
        if (found.size() >= MAX_SKILLS) return;
        for (String f : found) if (RecAgencySkills.sameSkill(f, skill)) return;
        found.add(skill);
    }
}
