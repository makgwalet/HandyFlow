package za.co.handyflow.platform.accountant.application.internal;

import java.time.LocalDate;
import java.time.MonthDay;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * The few deadline rules a practice may change through an approved DEADLINES rule set. Everything else
 * (which returns a client files, VAT periods, ITR dates) stays in {@link DeadlineRules}.
 *
 * <p>The rule set content is plain lines, one setting per line, {@code key = value}; blank lines and lines
 * starting with # are ignored:
 * <pre>
 * emp201Day = 7
 * vatDue = LAST_BUSINESS_DAY      (or DAY_25)
 * emp501Annual = 05-31
 * emp501Interim = 10-31
 * itr12NonProv.2027 = 2027-10-23   (closing date from the SARS filing-season notice, one line per year)
 * itr12Prov.2027 = 2028-01-23
 * itr12T.2027 = 2028-01-23
 * </pre>
 * Settings that are left out keep the built-in default. A weekend or public holiday moves a date to the
 * business day before it, as for every other deadline.
 */
public record DeadlineSettings(int emp201Day, String vatDue, MonthDay emp501Annual, MonthDay emp501Interim,
                               Map<String, LocalDate> filingSeasons) {

    public static final String LAST_BUSINESS_DAY = "LAST_BUSINESS_DAY", DAY_25 = "DAY_25";
    public static final Set<String> KEYS = Set.of("emp201Day", "vatDue", "emp501Annual", "emp501Interim");
    /** Setting name (before the year) to the filing type the deadline engine uses. */
    private static final Map<String, String> SEASON_KEYS = Map.of(
            "itr12NonProv", DeadlineRules.ITR12_NONPROV, "itr12Prov", DeadlineRules.ITR12_PROV, "itr12T", DeadlineRules.ITR12T);

    public static final DeadlineSettings DEFAULT =
            new DeadlineSettings(7, LAST_BUSINESS_DAY, MonthDay.of(5, 31), MonthDay.of(10, 31), Map.of());

    /** Either the settings or the reason the text cannot be used. */
    public record Result(DeadlineSettings settings, String problem) {}

    public static Result parse(String content) {
        if (content == null || content.isBlank()) return new Result(null, "Add the rules themselves.");
        Map<String, String> kv = new LinkedHashMap<>();
        int n = 0;
        for (String raw : content.split("\\R")) {
            n++;
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            int eq = line.indexOf('=');
            if (eq < 1) return bad("Line " + n + " must look like  key = value.");
            String k = line.substring(0, eq).trim(), v = line.substring(eq + 1).trim();
            if (!KEYS.contains(k) && seasonKey(k) == null)
                return bad("Line " + n + ": unknown setting '" + k + "'. Use emp201Day, vatDue, emp501Annual, emp501Interim, or itr12NonProv.YYYY / itr12Prov.YYYY / itr12T.YYYY.");
            if (v.isEmpty()) return bad("Line " + n + ": give a value for " + k + ".");
            if (kv.put(k, v) != null) return bad("Line " + n + ": " + k + " appears twice.");
        }
        if (kv.isEmpty()) return bad("Give at least one setting.");
        DeadlineSettings d = DEFAULT;
        int emp201 = d.emp201Day();
        String vat = d.vatDue();
        MonthDay annual = d.emp501Annual(), interim = d.emp501Interim();
        Map<String, LocalDate> seasons = new LinkedHashMap<>();
        try {
            for (Map.Entry<String, String> e : kv.entrySet()) {
                String sk = seasonKey(e.getKey());
                if (sk == null) continue;
                LocalDate closes = LocalDate.parse(e.getValue());
                int taxYear = Integer.parseInt(e.getKey().substring(e.getKey().indexOf('.') + 1));
                if (closes.getYear() < taxYear || closes.getYear() > taxYear + 2) return bad(e.getKey() + ": the closing date " + closes + " is not near tax year " + taxYear + ".");
                seasons.put(sk + ":" + taxYear, closes);
            }
            if (kv.containsKey("emp201Day")) {
                emp201 = Integer.parseInt(kv.get("emp201Day"));
                if (emp201 < 1 || emp201 > 28) return bad("emp201Day must be between 1 and 28.");
            }
            if (kv.containsKey("vatDue")) {
                vat = kv.get("vatDue").toUpperCase();
                if (!LAST_BUSINESS_DAY.equals(vat) && !DAY_25.equals(vat)) return bad("vatDue must be LAST_BUSINESS_DAY or DAY_25.");
            }
            if (kv.containsKey("emp501Annual")) annual = monthDay(kv.get("emp501Annual"));
            if (kv.containsKey("emp501Interim")) interim = monthDay(kv.get("emp501Interim"));
        } catch (NumberFormatException e) {
            return bad("emp201Day must be a whole number.");
        } catch (java.time.DateTimeException | IllegalArgumentException e) {
            return bad("Dates must look like MM-DD for emp501 (05-31) and YYYY-MM-DD for the ITR12 closing dates (2027-10-23).");
        }
        return new Result(new DeadlineSettings(emp201, vat, annual, interim, Map.copyOf(seasons)), null);
    }

    /** The filing type for "itr12NonProv.2027", or null when the name is not of that form. */
    private static String seasonKey(String k) {
        int dot = k.indexOf('.');
        if (dot < 1 || !SEASON_KEYS.containsKey(k.substring(0, dot)) || !k.substring(dot + 1).matches("20\\d\\d")) return null;
        return SEASON_KEYS.get(k.substring(0, dot));
    }

    private static MonthDay monthDay(String s) {
        if (!s.matches("\\d{2}-\\d{2}")) throw new IllegalArgumentException(s);
        return MonthDay.parse("--" + s);
    }

    private static Result bad(String why) { return new Result(null, why); }
}
