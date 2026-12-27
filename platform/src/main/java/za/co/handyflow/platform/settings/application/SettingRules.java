package za.co.handyflow.platform.settings.application;

import com.fasterxml.jackson.databind.ObjectMapper;
import za.co.handyflow.platform.shared.SettingDefinition;
import za.co.handyflow.platform.shared.SettingDefinition.Choice;
import za.co.handyflow.platform.shared.SettingDefinition.Type;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/** Reading, checking and writing one value by its definition. No database, no Spring. */
public final class SettingRules {

    /** What is wrong with a value, in words for the person who typed it. */
    static final class Wrong extends RuntimeException { Wrong(String message) { super(message); } }

    static final int REASON_MOST = 300, REASON_LEAST = 5, TEXT_MOST = 255, LONG_TEXT_MOST = 4000;

    private static final ObjectMapper JSON = new ObjectMapper().enable(com.fasterxml.jackson.databind.DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);
    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$"), PHONE = Pattern.compile("^\\+?[0-9 ()\\-]{5,30}$");

    private SettingRules() {}

    /** From JSON to the Java value of the definition; refuses what does not fit. Blank text is empty. */
    static Object read(SettingDefinition d, Object raw) {
        Object v = switch (d.type()) {
            case TEXT, LONG_TEXT, EMAIL, PHONE, CHOICE -> text(raw);
            case YES_NO -> raw == null || raw instanceof Boolean ? raw : no("Choose yes or no.");
            case WHOLE -> whole(raw);
            case DECIMAL, MONEY, PERCENT -> decimal(raw);
            case CHOICES -> list(raw).stream().map(SettingRules::text).filter(Objects::nonNull).distinct().sorted().toList();
            case WHOLE_LIST -> list(raw).stream().map(SettingRules::whole).filter(Objects::nonNull).toList();
        };
        if (v == null || v instanceof List<?> l && l.isEmpty()) {
            if (d.required()) no(d.type() == Type.CHOICE ? "Choose one." : "Fill this in.");
            return v;
        }
        switch (d.type()) {
            case TEXT, LONG_TEXT, EMAIL, PHONE -> {
                String s = (String) v;
                int most = d.most() != null ? d.most().intValue() : d.type() == Type.LONG_TEXT ? LONG_TEXT_MOST : TEXT_MOST;
                if (s.length() > most) no("Use at most " + most + " characters.");
                if (d.type() == Type.EMAIL && !EMAIL.matcher(s).matches()) no("Enter an email address, for example accounts@company.co.za.");
                if (d.type() == Type.PHONE && !PHONE.matcher(s).matches()) no("Enter a phone number: digits, with an optional + at the start.");
            }
            case CHOICE -> known(d, (String) v);
            case CHOICES -> { for (Object o : (List<?>) v) known(d, (String) o); }
            case WHOLE_LIST -> { for (Object o : (List<?>) v) range(d, new BigDecimal((Integer) o)); }
            case WHOLE -> range(d, new BigDecimal((Integer) v));
            case DECIMAL, MONEY, PERCENT -> {
                BigDecimal n = (BigDecimal) v;
                int places = d.decimals();
                if (n.stripTrailingZeros().scale() > places) no("Use at most " + places + " decimals.");
                if (n.precision() - n.scale() > 11) no("That number is too large.");
                range(d, n);
            }
            default -> { }
        }
        return v;
    }

    /** The value as JSON, always written in the same way, so that two equal values have equal text. */
    static String write(Object v) {
        try { return JSON.writeValueAsString(plain(v)); } catch (com.fasterxml.jackson.core.JsonProcessingException e) { throw new IllegalStateException(e); }
    }

    static Object parse(String json) {
        try { return json == null ? null : JSON.readValue(json, Object.class); } catch (com.fasterxml.jackson.core.JsonProcessingException e) { throw new IllegalStateException(e); }
    }

    static boolean same(Object a, Object b) { return write(a).equals(write(b)); }

    /** For the answer of an endpoint. Decimals go out as text, as money does everywhere, so that a browser does not round them. */
    static Object shown(SettingDefinition d, Object v) {
        if (v == null || v instanceof String s && s.isEmpty()) return null;
        if (d.sensitive()) { String s = String.valueOf(v); return s.length() > 7 ? "•••• " + s.substring(s.length() - 4) : "••••"; }
        return v instanceof BigDecimal ? plain(v) : v;
    }

    /** Changes with the value and with the number of the last version, so a change made in the old screen of a module is noticed too. */
    static String token(int version, Object value) { return version + "." + Integer.toHexString(write(value).hashCode()); }

    static String reasonProblem(boolean needed, String reason) {
        String r = reason == null ? "" : reason.trim();
        if (r.length() > REASON_MOST) return "Keep the reason to " + REASON_MOST + " characters.";
        return needed && r.length() < REASON_LEAST ? "Say why, in a few words." : null;
    }

    private static Object plain(Object v) {
        if (v instanceof BigDecimal n) return n.signum() == 0 ? "0" : n.stripTrailingZeros().toPlainString();
        if (v instanceof String s) return s.isBlank() ? null : s;
        if (v instanceof List<?> l) return l.stream().map(SettingRules::plain).toList();
        return v;
    }

    private static String text(Object raw) {
        if (raw == null) return null;
        if (!(raw instanceof String s)) return (String) no("Enter text.");
        String t = s.strip();
        return t.isEmpty() ? null : t;
    }

    private static Integer whole(Object raw) {
        BigDecimal n = decimal(raw);
        if (n == null) return null;
        try { return n.intValueExact(); } catch (ArithmeticException e) { return (Integer) no("Enter a whole number."); }
    }

    private static BigDecimal decimal(Object raw) {
        if (raw == null) return null;
        String s = raw instanceof Number || raw instanceof String ? raw.toString().strip().replace(" ", "") : null;
        if (s != null && s.isEmpty()) return null;
        // No powers of ten: 1e999999999 would take all memory when written out.
        if (s == null || !s.matches("-?[0-9]{1,20}([.,][0-9]{1,10})?")) return (BigDecimal) no("Enter a number.");
        return new BigDecimal(s.replace(',', '.'));
    }

    private static List<?> list(Object raw) {
        if (raw == null) return new ArrayList<>();
        if (!(raw instanceof List<?> l)) return (List<?>) no("Give a list.");
        if (l.size() > 100) no("That list is too long.");
        return l;
    }

    private static void known(SettingDefinition d, String v) {
        if (d.choices().stream().map(Choice::value).noneMatch(v::equals)) no("Choose one of the list.");
    }

    private static void range(SettingDefinition d, BigDecimal n) {
        boolean low = d.least() != null && n.compareTo(d.least()) < 0, high = d.most() != null && n.compareTo(d.most()) > 0;
        if (!low && !high) return;
        if (d.least() != null && d.most() != null) no("Enter a number from " + d.least().toPlainString() + " to " + d.most().toPlainString() + ".");
        no(low ? "Enter " + d.least().toPlainString() + " or more." : "Enter " + d.most().toPlainString() + " or less.");
    }

    private static Object no(String message) { throw new Wrong(message); }
}
