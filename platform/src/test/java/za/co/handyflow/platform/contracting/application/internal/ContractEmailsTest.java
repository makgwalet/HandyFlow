package za.co.handyflow.platform.contracting.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.email.CustomerEmail;
import za.co.handyflow.platform.shared.email.CustomerEmail.Brand;
import za.co.handyflow.platform.shared.email.CustomerEmail.Content;

import static org.junit.jupiter.api.Assertions.*;

class ContractEmailsTest {
    private static final Brand BRAND = new Brand("Acme Builders", "#112233", null, "", null, "");

    private static String html(Content c) { return CustomerEmail.html(BRAND, c); }

    @Test
    void whatAPersonTypesIsNeverMarkup() {
        String evil = "<script>alert(1)</script>";
        String h = html(ContractEmails.signingInvitation(evil, evil, "CTR-1", "NDA", "https://x.test/sign/abc", false))
                + html(ContractEmails.declined(evil, evil, evil, "CTR-1", evil, "https://x.test"))
                + html(ContractEmails.amendmentRequested(evil, evil, evil, "CTR-1", evil, evil, "https://x.test"))
                + html(ContractEmails.withdrawn(evil, evil, "CTR-1", evil, "now"));
        assertFalse(h.contains("<script>"));
        assertTrue(h.contains("&lt;script&gt;"));
    }

    @Test
    void invitationCarriesTheLinkAndNothingAboutWhatTheLawSays() {
        String h = html(ContractEmails.signingInvitation("Alice", "Supply deal", "CTR-2", "SUPPLY", "https://x.test/sign/tok", false));
        assertTrue(h.contains("https://x.test/sign/tok"));
        assertTrue(h.contains("Acme Builders"));
        assertFalse(h.toLowerCase().contains("legally binding"));
        assertFalse(h.contains("ECT"));
    }

    @Test
    void declineReasonIsShownToStaffButTheClosedNoticeToOthersHasNone() {
        String staff = html(ContractEmails.declined("Thandi", "Alice", "Deal", "CTR-3", "Price is wrong", "https://x.test"));
        assertTrue(staff.contains("Price is wrong"));
        String other = html(ContractEmails.withdrawn("Bob", "Deal", "CTR-3", "A signer declined, so this contract will not be signed in its current form.", "now"));
        assertFalse(other.contains("Price is wrong"));
    }

    @Test
    void executedSaysWhetherTheCopyIsAttached() {
        assertTrue(html(ContractEmails.executed("A", "T", "N", "today", true, "https://x.test", false)).contains("attached"));
        assertTrue(html(ContractEmails.executed("A", "T", "N", "today", false, "https://x.test", false)).contains("could not be attached"));
    }

    @Test
    void renewalReminderGoesToStaffWithTheRightUrgency() {
        String h = html(ContractEmails.renewalReminder("Deal", "CTR-4", 3, "2027-01-01", true, "https://x.test"));
        assertTrue(h.contains("ends in 3 days"));
        assertTrue(h.contains("https://x.test/contracts"));
        assertTrue(h.contains("Days left"));
    }

    @Test
    void otpEmailShowsTheCode() {
        assertTrue(html(ContractEmails.otp("Alice", "123456", "Deal")).contains("123456"));
    }
}
