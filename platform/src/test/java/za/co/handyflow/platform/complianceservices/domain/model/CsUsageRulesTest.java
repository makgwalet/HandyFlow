package za.co.handyflow.platform.complianceservices.domain.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.complianceservices.domain.model.CsUsageRules.Month;
import za.co.handyflow.platform.complianceservices.domain.model.CsUsageRules.Point;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CsUsageRulesTest {

    private static Point p(String date, int clients, int staff, int portal, int agreements, int sms, int quotes) {
        return new Point(LocalDate.parse(date), clients, staff, portal, agreements, sms, quotes);
    }

    @Test
    @DisplayName("Each month shows the highest count of clients, staff, portal users and agreements, and the final figure for texts and quotes")
    void byMonth() {
        List<Month> m = CsUsageRules.byMonth(List.of(
                p("2027-02-03", 40, 5, 10, 8, 10, 2),
                p("2027-02-20", 45, 4, 12, 9, 60, 5),
                p("2027-02-27", 43, 5, 11, 9, 75, 6),
                p("2027-03-01", 44, 5, 11, 9, 2, 0)));
        assertThat(m).hasSize(2);
        Month feb = m.get(0);
        assertThat(feb.month()).isEqualTo(YearMonth.of(2027, 2));
        assertThat(feb.days()).isEqualTo(3);
        assertThat(feb.peakActiveClients()).isEqualTo(45);
        assertThat(feb.peakStaffUsers()).isEqualTo(5);
        assertThat(feb.peakPortalUsers()).isEqualTo(12);
        assertThat(feb.peakActiveAgreements()).isEqualTo(9);
        assertThat(feb.smsSent()).isEqualTo(75);
        assertThat(feb.quotes()).isEqualTo(6);
        assertThat(m.get(1).smsSent()).isEqualTo(2);
    }

    @Test
    @DisplayName("Points given out of order are sorted, and nothing gives nothing")
    void order() {
        List<Month> m = CsUsageRules.byMonth(List.of(p("2027-02-27", 1, 1, 1, 1, 9, 9), p("2027-02-03", 1, 1, 1, 1, 1, 1)));
        assertThat(m.get(0).smsSent()).isEqualTo(9);
        assertThat(CsUsageRules.byMonth(List.of())).isEmpty();
    }
}
