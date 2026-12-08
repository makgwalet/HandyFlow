package za.co.handyflow.platform.fleet.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.email.CustomerEmail.Tone;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class FleetEmailsTest {

    private static final LocalDate EXPIRY = LocalDate.of(2026, 12, 21);

    @Test
    void reminderBeforeExpiryAsksForRenewal() {
        var c = FleetEmails.driverReminder("Kalahari Haulage", "Sipho", "Driving licence", EXPIRY, 14);
        assertThat(c.greeting()).isEqualTo("Hello Sipho,");
        assertThat(c.heading()).isEqualTo("Driving licence due for renewal");
        assertThat(c.paragraphs().get(0)).isEqualTo("Your driving licence expires in 14 days (21 Dec 2026).");
        assertThat(c.callout().tone()).isEqualTo(Tone.WARN);
        assertThat(c.callout().text()).isEqualTo("Valid for 14 more days.");
        assertThat(c.facts()).extracting(f -> f.label() + "=" + f.value())
                .containsExactly("Document=Driving licence", "Expiry date=21 Dec 2026", "Status=expiring in 14 days");
        assertThat(c.footnote()).contains("Kalahari Haulage");
    }

    @Test
    void reminderLongBeforeIsOnlyInformation() {
        assertThat(FleetEmails.driverReminder("K", "S", "PrDP", EXPIRY, 60).callout().tone()).isEqualTo(Tone.INFO);
    }

    @Test
    void expiredReminderSaysNotToDrive() {
        var c = FleetEmails.driverReminder("K", "Sipho", "PrDP", EXPIRY, -7);
        assertThat(c.heading()).isEqualTo("PrDP expired");
        assertThat(c.paragraphs().get(0)).isEqualTo("Your PrDP expired 7 days ago (21 Dec 2026).");
        assertThat(c.paragraphs().get(1)).contains("may not drive");
        assertThat(c.callout().tone()).isEqualTo(Tone.URGENT);
        assertThat(c.callout().text()).isEqualTo("Not valid for driving.");
    }

    @Test
    void subjectsReadNaturally() {
        assertThat(FleetEmails.driverReminderSubject("Driving licence", 14)).isEqualTo("Your driving licence expires in 14 days");
        assertThat(FleetEmails.driverReminderSubject("Driving licence", -3)).isEqualTo("Your driving licence expired 3 days ago");
        assertThat(FleetEmails.driverReminderSubject("Driving licence", 0)).isEqualTo("Your driving licence expires today");
    }

    @Test
    void missingNameStillGreets() {
        assertThat(FleetEmails.driverReminder("K", null, "Driving licence", EXPIRY, 7).greeting()).isEqualTo("Hello,");
    }

    @Test
    void purchaseOrderEmailCarriesTheFacts() {
        var in = new FleetEmails.PurchaseOrderIn("Kalahari Haulage", "Germiston Truck & Tyre CC", "PO-2026-0377", "WO-2026-0377",
                "CA 123-456", "Toyota Hilux", "Replace front tyres", new BigDecimal("18855"), LocalDate.of(2026, 12, 10));
        assertThat(FleetEmails.purchaseOrderSubject(in)).isEqualTo("Purchase order PO-2026-0377 from Kalahari Haulage");
        var c = FleetEmails.purchaseOrder(in);
        assertThat(c.greeting()).isEqualTo("Hello Germiston Truck & Tyre CC,");
        assertThat(c.facts()).extracting(f -> f.label() + "=" + f.value()).containsExactly(
                "Purchase order=PO-2026-0377", "Vehicle=CA 123-456 (Toyota Hilux)", "Work=Replace front tyres",
                "Approved amount=R 18 855.00 excl. VAT", "Booked for=10 Dec 2026");
        assertThat(c.paragraphs().get(0)).contains("PO-2026-0377");
        assertThat(c.footnote()).isEqualTo("Work order reference: WO-2026-0377.");
    }

    @Test
    void purchaseOrderLeavesOutFactsItDoesNotHave() {
        var in = new FleetEmails.PurchaseOrderIn("K", "W", "PO-1", "WO-1", null, null, null, null, null);
        assertThat(FleetEmails.purchaseOrder(in).facts()).extracting(f -> f.label()).containsExactly("Purchase order");
    }

    @Test
    void addressCheck() {
        assertThat(FleetEmails.looksLikeEmail("orders@workshop.co.za")).isTrue();
        assertThat(FleetEmails.looksLikeEmail(" orders@workshop.co.za ")).isTrue();
        assertThat(FleetEmails.looksLikeEmail("orders@workshop")).isFalse();
        assertThat(FleetEmails.looksLikeEmail("two words@x.co")).isFalse();
        assertThat(FleetEmails.looksLikeEmail(null)).isFalse();
        assertThat(FleetEmails.looksLikeEmail("")).isFalse();
    }

    @Test
    void fineNoticeTellsTheDriverWhatAndByWhen() {
        var in = new FleetEmails.FineNoticeIn("Kalahari Haulage", "Thabo", "N-100", "CA123456", "Speeding 78 in a 60", java.time.Instant.parse("2026-10-01T08:30:00Z"),
                "N1 near Polokwane", new BigDecimal("1000"), LocalDate.of(2026, 11, 6), true);
        assertThat(FleetEmails.fineNoticeSubject(in)).isEqualTo("Traffic fine N-100 for CA123456");
        var c = FleetEmails.fineNotice(in);
        assertThat(c.greeting()).isEqualTo("Hello Thabo,");
        assertThat(c.facts()).extracting(f -> f.label() + "=" + f.value()).contains("Notice number=N-100", "When=1 Oct 2026 at 10:30", "Fine=R 1 000.00", "Respond by=6 Nov 2026");
        assertThat(c.paragraphs()).anyMatch(p -> p.contains("recovered from you"));
        assertThat(c.callout().text()).isEqualTo("Act before 6 Nov 2026.");
    }

    @Test
    void fineNoticeWithoutRecoveryOrDeadlineStaysQuiet() {
        var in = new FleetEmails.FineNoticeIn("Kalahari Haulage", null, "N-100", "CA123456", "Speeding", java.time.Instant.parse("2026-10-01T08:30:00Z"), null, new BigDecimal("1000"), null, false);
        var c = FleetEmails.fineNotice(in);
        assertThat(c.greeting()).isEqualTo("Hello,");
        assertThat(c.callout()).isNull();
        assertThat(c.paragraphs()).noneMatch(p -> p.contains("recovered"));
        assertThat(c.facts()).noneMatch(f -> f.label().equals("Where") || f.label().equals("Respond by"));
    }
}
