package za.co.handyflow.platform.recruitmentagency.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyInterviewInvite.Details;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyInterviewInvite.Email;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyInterviewInvite.Kind;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class RecAgencyInterviewInviteTest {

    // 12:30 UTC is 14:30 in South Africa
    private static final Instant START = Instant.parse("2026-12-03T12:30:00Z");

    private static Details details(String kind, String location) {
        return new Details(UUID.fromString("00000000-0000-0000-0000-000000000001"), 2, "Vuka Recruitment", "hello@vuka.example", "011 555 0100",
                "Jane Mokoena", "jane@example.com", "Fleet Manager", 1, kind, START, 45, location, "Sam Dlamini");
    }

    @Test
    void theInvitationSaysWhenInSouthAfricanTimeAndNamesTheAgencyAndRole() {
        Email e = RecAgencyInterviewInvite.build(Kind.INVITE, details("VIDEO", "https://meet.example/abc"));
        assertThat(e.subject()).isEqualTo("Interview invitation: Fleet Manager");
        assertThat(e.text()).startsWith("Hi Jane,").contains("Vuka Recruitment").contains("Thursday, 3 December 2026 at 14:30").contains("45 minutes")
                .contains("Video call: https://meet.example/abc").contains("Speaking with: Sam Dlamini").contains("hello@vuka.example");
        assertThat(e.html()).contains("<a href=\"https://meet.example/abc\">");
        assertThat(e.icsMethod()).isEqualTo("REQUEST");
    }

    @Test
    void theHowLineFitsTheTypeOfInterview() {
        assertThat(RecAgencyInterviewInvite.howLine(details("PHONE", "082 555 0000"))).isEqualTo("Phone call, we will call you on 082 555 0000");
        assertThat(RecAgencyInterviewInvite.howLine(details("PHONE", null))).isEqualTo("Phone call, we will call you");
        assertThat(RecAgencyInterviewInvite.howLine(details("IN_PERSON", "12 Main Road, Sandton"))).isEqualTo("In person at 12 Main Road, Sandton");
        assertThat(RecAgencyInterviewInvite.howLine(details("VIDEO", null))).contains("link will follow");
    }

    @Test
    void aCancellationHasNoTimeDetailsAndCancelsTheCalendarEntry() {
        Email e = RecAgencyInterviewInvite.build(Kind.CANCEL, details("VIDEO", "https://meet.example/abc"));
        assertThat(e.subject()).isEqualTo("Interview cancelled: Fleet Manager");
        assertThat(e.text()).contains("has been cancelled").doesNotContain("Speaking with");
        assertThat(e.icsMethod()).isEqualTo("CANCEL");
        assertThat(e.ics()).contains("METHOD:CANCEL").contains("STATUS:CANCELLED").doesNotContain("BEGIN:VALARM");
    }

    @Test
    void theReminderAndTheChangeAreWordedAsSuch() {
        assertThat(RecAgencyInterviewInvite.build(Kind.REMINDER, details("PHONE", null)).subject()).isEqualTo("Reminder: your interview for Fleet Manager on Thursday 3 December");
        assertThat(RecAgencyInterviewInvite.build(Kind.UPDATE, details("PHONE", null)).text()).contains("has changed");
    }

    @Test
    void theCalendarFileIsWellFormedAndKeepsTheSameIdSoAChangeReplacesTheOldEntry() {
        String ics = RecAgencyInterviewInvite.build(Kind.UPDATE, details("IN_PERSON", "12 Main Road, Sandton")).ics();
        assertThat(ics).startsWith("BEGIN:VCALENDAR\r\n").endsWith("END:VCALENDAR\r\n")
                .contains("UID:00000000-0000-0000-0000-000000000001@handyflow").contains("SEQUENCE:2")
                .contains("DTSTART:20261203T123000Z").contains("DTEND:20261203T131500Z")
                .contains("LOCATION:12 Main Road\\, Sandton").contains("ORGANIZER;CN=\"Vuka Recruitment\":mailto:hello@vuka.example")
                .contains("ATTENDEE;CN=\"Jane Mokoena\"").contains("BEGIN:VALARM");
        assertThat(ics.split("\r\n")).allSatisfy(line -> assertThat(line.length()).isLessThanOrEqualTo(75));
    }

    @Test
    void longLinesAreFoldedAndSpecialCharactersEscaped() {
        String folded = RecAgencyInterviewInvite.fold("X:" + "a".repeat(200));
        assertThat(folded.split("\r\n")).allSatisfy(l -> assertThat(l.length()).isLessThanOrEqualTo(75));
        assertThat(folded.replace("\r\n ", "")).isEqualTo("X:" + "a".repeat(200));
        assertThat(RecAgencyInterviewInvite.escIcs("a,b;c\\d\ne")).isEqualTo("a\\,b\\;c\\\\d\\ne");
    }

    @Test
    void nothingTypedByAStaffMemberCanBreakOutOfTheHtml() {
        Details d = new Details(UUID.randomUUID(), 1, "<b>Evil</b> & Co", null, null, "Jane <script>", "jane@example.com", "Role \"X\"", 1, "IN_PERSON",
                START, 60, "<img src=x onerror=alert(1)>", "A<B");
        String html = RecAgencyInterviewInvite.build(Kind.INVITE, d).html();
        assertThat(html).doesNotContain("<script>").doesNotContain("<img").doesNotContain("<b>Evil").contains("&lt;b&gt;Evil&lt;/b&gt; &amp; Co");
    }

    @Test
    void aWebAddressInsideALineBecomesALinkButAScriptAddressDoesNot() {
        Email ok = RecAgencyInterviewInvite.build(Kind.INVITE, details("VIDEO", "Zoom https://zoom.example/j/1 passcode 99"));
        assertThat(ok.html()).contains("<a href=\"https://zoom.example/j/1\">");
        Email bad = RecAgencyInterviewInvite.build(Kind.INVITE, details("VIDEO", "javascript:alert(1)"));
        assertThat(bad.html()).doesNotContain("<a href=\"javascript");
    }

    @Test
    void theClientIsNeverNamed() {
        assertThat(RecAgencyInterviewInvite.build(Kind.INVITE, details("PHONE", null)).text().toLowerCase()).doesNotContain("client");
    }

    @Test
    void aMissingNameOrAgencyStillReadsWell() {
        Details d = new Details(UUID.randomUUID(), 1, null, null, null, null, null, null, 1, "PHONE", START, 30, null, null);
        Email e = RecAgencyInterviewInvite.build(Kind.INVITE, d);
        assertThat(e.text()).startsWith("Hi there,").contains("Our recruitment team").contains("the role");
    }

    @Test
    void theReplyLinkIsInTheInvitationOnlyWhenThereIsOneAndNeverInACancellation() {
        Details d = new Details(UUID.randomUUID(), 1, "Vuka Recruitment", "hello@vuka.example", null, "Jane Mokoena", "jane@example.com", "Fleet Manager", 1,
                "VIDEO", START, 45, "https://meet.example/abc", null, "https://app.example/interview-reply/TOKEN123");
        Email invite = RecAgencyInterviewInvite.build(Kind.INVITE, d);
        assertThat(invite.text()).contains("https://app.example/interview-reply/TOKEN123");
        assertThat(invite.html()).contains("href=\"https://app.example/interview-reply/TOKEN123\"").contains("Confirm or decline");
        assertThat(RecAgencyInterviewInvite.build(Kind.CANCEL, d).text()).doesNotContain("interview-reply");
        assertThat(RecAgencyInterviewInvite.build(Kind.INVITE, details("VIDEO", null)).text()).doesNotContain("interview-reply").contains("reply to this email");
    }

    @Test
    void theTextMessageIsShortNamesTheAgencyAndRoleAndCarriesTheLink() {
        Details d = new Details(UUID.randomUUID(), 1, "Vuka Recruitment", null, null, "Jane Mokoena", null, "Fleet Manager", 1, "VIDEO", START, 45, null, null,
                "https://app.example/interview-reply/TOKEN123");
        String sms = RecAgencyInterviewInvite.smsText(d);
        assertThat(sms).startsWith("Hi Jane, Vuka Recruitment: interview for Fleet Manager on Thu 3 Dec at 14:30.").endsWith("https://app.example/interview-reply/TOKEN123");
        assertThat(sms.length()).isLessThan(200);
    }
}
