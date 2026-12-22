package za.co.handyflow.platform.shared;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * Keeps a true/false value encrypted in a text column, the way {@link EncryptedStringConverter} does for text.
 * A value saved before the column was encrypted ("true", "false", "t", "f") is read as it is, so old rows keep working until
 * they are converted. Nothing is stored for null.
 */
@Converter
public class EncryptedBooleanConverter implements AttributeConverter<Boolean, String> {

    private final EncryptedStringConverter text = new EncryptedStringConverter();

    @Override
    public String convertToDatabaseColumn(Boolean attribute) {
        return attribute == null ? null : text.convertToDatabaseColumn(attribute ? "true" : "false");
    }

    @Override
    public Boolean convertToEntityAttribute(String stored) {
        return parse(text.convertToEntityAttribute(stored));
    }

    /**
     * The flag from a value read straight from the database (by SQL, not through the entity): a boolean, or the stored text,
     * encrypted or not. Null when nothing is stored.
     */
    public static Boolean read(Object stored) {
        if (stored == null) return null;
        if (stored instanceof Boolean b) return b;
        return parse(EncryptedStringConverter.decode(String.valueOf(stored)));
    }

    /** True for "true" or "t" (any case), false for anything else, null for null or blank. */
    static Boolean parse(String plain) {
        if (plain == null || plain.isBlank()) return null;
        String v = plain.trim().toLowerCase(java.util.Locale.ROOT);
        return v.equals("true") || v.equals("t");
    }
}
