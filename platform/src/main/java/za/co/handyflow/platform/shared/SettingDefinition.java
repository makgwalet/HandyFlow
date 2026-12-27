package za.co.handyflow.platform.shared;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

/**
 * One setting, as its module declares it. The screen, the checks on the server, who may see or change it, and its history all follow from this.
 * <p>
 * Values are plain Java: TEXT, LONG_TEXT, EMAIL, PHONE and CHOICE are String, YES_NO is Boolean, WHOLE is Integer, DECIMAL, MONEY and PERCENT are BigDecimal, CHOICES is a
 * List of String and WHOLE_LIST a List of Integer. Null means empty, and only where {@link #required} is false.
 *
 * @param key          never changes and never gets another meaning; for example invoicing.approval.limit
 * @param standard     what applies when the company has set nothing
 * @param least        smallest number allowed, or null @param most largest number or longest text, or null
 * @param choices      for CHOICE and CHOICES
 * @param places       where it may have a value of its own. COMPANY always; ENTITY and UNIT only when the module really asks for them ({@link SettingOverrides})
 * @param read         any one of these rights shows it @param write any one of these rights changes it, and shows it as well
 * @param sensitive    never leaves the server whole, and is encrypted in the history
 * @param reason       a change needs a reason in words
 * @param secondPerson a change waits for somebody else. Not built yet: the server does not start with one
 * @param decimals     how many the module's column keeps
 * @param shape        goes up when the way a value is written changes; then {@link SettingsContributor#convert} reads the older ones
 */
public record SettingDefinition(String key, Type type, String label, String help, Object standard, boolean required, BigDecimal least, BigDecimal most, String unit, List<Choice> choices,
                                Set<Place> places, Set<String> read, Set<String> write, boolean sensitive, boolean reason, boolean secondPerson, int shape, int decimals) {

    public enum Type { TEXT, LONG_TEXT, EMAIL, PHONE, CHOICE, CHOICES, YES_NO, WHOLE, WHOLE_LIST, DECIMAL, MONEY, PERCENT }

    public enum Place { COMPANY, ENTITY, UNIT }

    public record Choice(String value, String label) {}

    public static SettingDefinition of(String key, Type type, String label, String help, Object standard, Set<String> read, String... write) {
        return new SettingDefinition(key, type, label, help, standard, type == Type.YES_NO, null, null, null, List.of(), Set.of(Place.COMPANY), read, Set.of(write), false, false, false, 1, type == Type.DECIMAL ? 4 : 2);
    }

    public SettingDefinition must() { return with(true, least, most, unit, choices, places, sensitive, reason); }
    public SettingDefinition between(Number from, Number to) { return with(required, number(from), number(to), unit, choices, places, sensitive, reason); }
    public SettingDefinition atMost(int characters) { return with(required, null, number(characters), unit, choices, places, sensitive, reason); }
    public SettingDefinition in(String word) { return with(required, least, most, word, choices, places, sensitive, reason); }
    public SettingDefinition from(Choice... list) { return with(required, least, most, unit, List.of(list), places, sensitive, reason); }
    /** The module asks {@link SettingOverrides} for it, so a legal entity, branch or site may have its own. */
    public SettingDefinition perBranch() { return with(required, least, most, unit, choices, Set.of(Place.values()), sensitive, reason); }
    public SettingDefinition hidden() { return with(required, least, most, unit, choices, places, true, reason); }
    public SettingDefinition withReason() { return with(required, least, most, unit, choices, places, sensitive, true); }
    public SettingDefinition shaped(int version) { return new SettingDefinition(key, type, label, help, standard, required, least, most, unit, choices, places, read, write, sensitive, reason, secondPerson, version, decimals); }
    public SettingDefinition decimals(int most) { return new SettingDefinition(key, type, label, help, standard, required, least, this.most, unit, choices, places, read, write, sensitive, reason, secondPerson, shape, most); }

    private SettingDefinition with(boolean required, BigDecimal least, BigDecimal most, String unit, List<Choice> choices, Set<Place> places, boolean sensitive, boolean reason) {
        return new SettingDefinition(key, type, label, help, standard, required, least, most, unit, choices, places, read, write, sensitive, reason, secondPerson, shape, decimals);
    }

    private static BigDecimal number(Number n) { return n == null ? null : new BigDecimal(n.toString()); }
}
