package za.co.handyflow.platform.fleet.application.internal;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PersonalIdMaskTest {

    @Test
    void showsOnlyTheLastFour() {
        assertThat(PersonalIdMask.mask("8501015800080")).isEqualTo("•••••••••" + "0080");
    }

    @Test
    void shortNumbersAreHiddenEntirely() {
        assertThat(PersonalIdMask.mask("1234")).isEqualTo("••••");
        assertThat(PersonalIdMask.mask("12")).isEqualTo("••");
    }

    @Test
    void nullAndBlankStayAsTheyAre() {
        assertThat(PersonalIdMask.mask(null)).isNull();
        assertThat(PersonalIdMask.mask("")).isEmpty();
    }

    @Test
    void aMaskedValueIsRecognised() {
        assertThat(PersonalIdMask.isMasked(PersonalIdMask.mask("8501015800080"))).isTrue();
        assertThat(PersonalIdMask.isMasked("*********0080")).isTrue();
        assertThat(PersonalIdMask.isMasked("8501015800080")).isFalse();
        assertThat(PersonalIdMask.isMasked(null)).isFalse();
    }

    @Test
    void anEditThatSendsTheMaskBackKeepsTheStoredNumber() {
        String stored = "8501015800080";
        assertThat(PersonalIdMask.forUpdate(PersonalIdMask.mask(stored), stored)).isEqualTo(stored);
    }

    @Test
    void anEditWithANewNumberOrBlankIsTakenAsTyped() {
        assertThat(PersonalIdMask.forUpdate("9001015800081", "8501015800080")).isEqualTo("9001015800081");
        assertThat(PersonalIdMask.forUpdate(null, "8501015800080")).isNull();
        assertThat(PersonalIdMask.forUpdate("", "8501015800080")).isEmpty();
    }

    @Test
    void onlyDriverManagersSeeTheFullNumber() {
        assertThat(PersonalIdMask.canSeeFull(List.of("FLEET_READ"))).isFalse();
        assertThat(PersonalIdMask.canSeeFull(List.of("FLEET_READ", "FLEET_TRIP_RECORD", "FLEET_WORKSHOP_MANAGE"))).isFalse();
        assertThat(PersonalIdMask.canSeeFull(List.of("FLEET_READ", "FLEET_DRIVER_MANAGE"))).isTrue();
        assertThat(PersonalIdMask.canSeeFull(List.of("FLEET_MANAGE"))).isTrue();
        assertThat(PersonalIdMask.canSeeFull(List.of("FLEET_ADMIN"))).isTrue();
        assertThat(PersonalIdMask.canSeeFull(null)).isFalse();
    }
}
