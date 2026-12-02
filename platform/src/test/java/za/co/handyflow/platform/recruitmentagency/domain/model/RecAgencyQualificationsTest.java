package za.co.handyflow.platform.recruitmentagency.domain.model;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RecAgencyQualificationsTest {

    private static int l(String s) { return RecAgencyQualifications.level(s); }

    @Test
    void commonSouthAfricanQualificationsAreReadAtTheRightLevel() {
        assertThat(l("Matric")).isEqualTo(1);
        assertThat(l("Grade 12")).isEqualTo(1);
        assertThat(l("National Senior Certificate")).isEqualTo(1);
        assertThat(l("N6 Engineering Studies")).isEqualTo(2);
        assertThat(l("Trade test, Electrician")).isEqualTo(2);
        assertThat(l("Short course certificate")).isEqualTo(2);
        assertThat(l("National Diploma in Logistics")).isEqualTo(3);
        assertThat(l("Higher Certificate in Management")).isEqualTo(3);
        assertThat(l("B.Com Accounting")).isEqualTo(4);
        assertThat(l("BCom")).isEqualTo(4);
        assertThat(l("BSc Computer Science")).isEqualTo(4);
        assertThat(l("Bachelor of Laws (LLB)")).isEqualTo(4);
        assertThat(l("BTech Mechanical")).isEqualTo(4);
        assertThat(l("BCom Honours")).isEqualTo(5);
        assertThat(l("Postgraduate diploma in finance")).isEqualTo(5);
        assertThat(l("MBA")).isEqualTo(6);
        assertThat(l("Master's in Public Health")).isEqualTo(6);
        assertThat(l("PhD Chemistry")).isEqualTo(7);
    }

    @Test
    void theHighestLevelMentionedWins() {
        assertThat(l("Matric, Diploma in Marketing, BCom Marketing")).isEqualTo(4);
    }

    @Test
    void somethingUnreadableOrEmptyIsZeroNotGuessed() {
        assertThat(l(null)).isZero();
        assertThat(l("  ")).isZero();
        assertThat(l("Self taught")).isZero();
        assertThat(l("Master electrician")).isZero();
    }

    @Test
    void labelsAreReadable() {
        assertThat(RecAgencyQualifications.label(4)).isEqualTo("degree");
        assertThat(RecAgencyQualifications.label(0)).isEqualTo("not recorded");
        assertThat(RecAgencyQualifications.label(99)).isEqualTo("not recorded");
    }
}
