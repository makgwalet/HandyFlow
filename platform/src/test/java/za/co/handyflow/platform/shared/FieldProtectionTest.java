package za.co.handyflow.platform.shared;

import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;

/** The keyed hash and the encrypted converters that keep HR details unreadable in the database. */
class FieldProtectionTest {

    private static final byte[] KEY = new byte[32];
    static { for (int i = 0; i < KEY.length; i++) KEY[i] = (byte) (i + 1); }
    private static final byte[] OTHER = new byte[32];
    static { for (int i = 0; i < OTHER.length; i++) OTHER[i] = (byte) (i + 50); }

    private static FieldEncryptionService service() {
        return new FieldEncryptionService(Base64.getEncoder().encodeToString(KEY));
    }

    @Test
    void hashIgnoresSpacesAndCase() {
        String a = FieldHash.of(KEY, "hr-employee-id", "8605140123082");
        assertThat(a.length() == 64 && a.matches("[0-9a-f]+")).isTrue();
        assertThat(FieldHash.of(KEY, "hr-employee-id", " 8605 14 0123 082 ")).isEqualTo(a);
        assertThat(FieldHash.of(KEY, "p", "ab12")).isEqualTo(FieldHash.of(KEY, "p", "AB 12"));
    }

    @Test
    void hashDependsOnTheKeyAndThePurpose() {
        String a = FieldHash.of(KEY, "hr-employee-id", "8605140123082");
        assertThat(a.equals(FieldHash.of(OTHER, "hr-employee-id", "8605140123082"))).isFalse();
        assertThat(a.equals(FieldHash.of(KEY, "something-else", "8605140123082"))).isFalse();
        assertThat(a.equals(FieldHash.of(KEY, "hr-employee-id", "8605140123083"))).isFalse();
        assertThat(a.contains("8605140123082")).isFalse();
    }

    @Test
    void nothingToHashGivesNull() {
        assertThat(FieldHash.of(KEY, "p", null)).isNull();
        assertThat(FieldHash.of(KEY, "p", "   ")).isNull();
    }

    @Test
    void textIsStoredEncryptedAndReadBack() {
        EncryptedStringConverter c = new EncryptedStringConverter(service());
        String stored = c.convertToDatabaseColumn("8605140123082");
        assertThat(stored.startsWith("enc1:")).isTrue();
        assertThat(stored.contains("8605140123082")).isFalse();
        assertThat(c.convertToEntityAttribute(stored)).isEqualTo("8605140123082");
        // Two saves of the same number are not the same text, so equal numbers cannot be told apart in the database.
        assertThat(stored.equals(c.convertToDatabaseColumn("8605140123082"))).isFalse();
        assertThat(c.convertToDatabaseColumn(null)).isNull();
        assertThat(c.convertToEntityAttribute("plain, saved before encryption")).isEqualTo("plain, saved before encryption");
    }

    @Test
    void theHashMatchesWhatTheStaticHelperGives() {
        new EncryptedStringConverter(service());
        assertThat(EncryptedStringConverter.hash("hr-employee-id", "8605 140123082")).isEqualTo(FieldHash.of(KEY, "hr-employee-id", "8605140123082"));
        assertThat(EncryptedStringConverter.decode(EncryptedStringConverter.encode("x1"))).isEqualTo("x1");
        assertThat(EncryptedStringConverter.decode("never encoded")).isEqualTo("never encoded");
        assertThat(EncryptedStringConverter.encode(null)).isNull();
    }

    @Test
    void flagsAreEncryptedAndOldPlainFlagsStillRead() {
        new EncryptedStringConverter(service());
        EncryptedBooleanConverter c = new EncryptedBooleanConverter();
        String yes = c.convertToDatabaseColumn(true);
        String no = c.convertToDatabaseColumn(false);
        assertThat(yes.startsWith("enc1:") && no.startsWith("enc1:")).isTrue();
        assertThat(c.convertToEntityAttribute(yes)).isEqualTo(true);
        assertThat(c.convertToEntityAttribute(no)).isEqualTo(false);
        assertThat(c.convertToEntityAttribute("true")).isEqualTo(true);
        assertThat(c.convertToEntityAttribute("false")).isEqualTo(false);
        assertThat(c.convertToEntityAttribute("t")).isEqualTo(true);
        assertThat(c.convertToDatabaseColumn(null)).isNull();
        assertThat(c.convertToEntityAttribute(null)).isNull();
        assertThat(EncryptedBooleanConverter.read(Boolean.TRUE)).isEqualTo(true);
        assertThat(EncryptedBooleanConverter.read(yes)).isEqualTo(true);
        assertThat(EncryptedBooleanConverter.read(null)).isNull();
    }
}
