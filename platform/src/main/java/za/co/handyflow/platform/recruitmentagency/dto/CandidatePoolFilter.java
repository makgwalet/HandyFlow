package za.co.handyflow.platform.recruitmentagency.dto;

import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyCandidateProfileRules;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencySkills;

import java.util.List;

/**
 * What the pool screen asks for. {@link #cleaned()} turns blanks into "no filter" and refuses values
 * that are not on the lists, so the query never has to guess.
 */
public record CandidatePoolFilter(String search, String city, String province, String notice, String workAuth,
                                  Integer minYears, boolean hasCv, String skills) {

    public static final int MAX_SKILL_FILTERS = 3;

    public static final CandidatePoolFilter NONE = new CandidatePoolFilter(null, null, null, null, null, null, false, null);

    public Cleaned cleaned() {
        String n = blank(notice);
        if (!n.isEmpty() && !RecAgencyCandidateProfileRules.NOTICE_PERIODS.contains(n)) {
            throw new IllegalArgumentException("Unknown notice period: " + notice);
        }
        String w = blank(workAuth);
        if (!w.isEmpty() && !RecAgencyCandidateProfileRules.WORK_AUTHORISATIONS.contains(w)) {
            throw new IllegalArgumentException("Unknown work authorisation: " + workAuth);
        }
        int years = minYears == null ? 0 : minYears;
        if (years < 0 || years > 60) throw new IllegalArgumentException("Minimum years must be between 0 and 60");
        List<String> tags = RecAgencySkills.parse(skills);
        if (tags.size() > MAX_SKILL_FILTERS) tags = tags.subList(0, MAX_SKILL_FILTERS);
        return new Cleaned(blank(search), blank(city), blank(province), n, w, years, hasCv ? "YES" : "",
                tags.size() > 0 ? tags.get(0) : "", tags.size() > 1 ? tags.get(1) : "", tags.size() > 2 ? tags.get(2) : "");
    }

    private static String blank(String s) {
        return s == null ? "" : s.trim();
    }

    /** Every value is set: empty text and 0 mean "no filter". */
    public record Cleaned(String search, String city, String province, String notice, String workAuth, int minYears,
                          String hasCv, String skillA, String skillB, String skillC) {
        /** What the query searches by: the whole skill with synonyms folded ("JS" finds "JavaScript"), empty for no filter. */
        public String keyA() { return RecAgencySkills.filterKey(skillA); }
        public String keyB() { return RecAgencySkills.filterKey(skillB); }
        public String keyC() { return RecAgencySkills.filterKey(skillC); }
    }
}
