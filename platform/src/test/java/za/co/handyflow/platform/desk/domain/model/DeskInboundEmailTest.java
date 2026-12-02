package za.co.handyflow.platform.desk.domain.model;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DeskInboundEmailTest {

    static final String TOKEN = "abcDEF1234567890-_xyz";

    @Test
    void replyAddressNeedsDomain() {
        assertThat(DeskInboundEmail.replyAddress("desk", TOKEN, "Mail.Example.com")).isEqualTo("desk+" + TOKEN + "@mail.example.com");
        assertThat(DeskInboundEmail.replyAddress("desk", TOKEN, "")).isNull();
        assertThat(DeskInboundEmail.replyAddress("desk", null, "mail.example.com")).isNull();
    }

    @Test
    void tokenIsReadFromTheRecipient() {
        assertThat(DeskInboundEmail.tokenFromRecipient("desk+" + TOKEN + "@mail.example.com", "desk", "mail.example.com")).isEqualTo(TOKEN);
        assertThat(DeskInboundEmail.tokenFromRecipient("Support <DESK+" + TOKEN + "@MAIL.example.com>", "desk", "mail.example.com")).isEqualTo(TOKEN);
        assertThat(DeskInboundEmail.tokenFromRecipient("a@x.com, desk+" + TOKEN + "@mail.example.com", "desk", "mail.example.com")).isEqualTo(TOKEN);
    }

    @Test
    void wrongDomainPrefixOrTokenIsRefused() {
        assertThat(DeskInboundEmail.tokenFromRecipient("desk+" + TOKEN + "@other.com", "desk", "mail.example.com")).isNull();
        assertThat(DeskInboundEmail.tokenFromRecipient("sales+" + TOKEN + "@mail.example.com", "desk", "mail.example.com")).isNull();
        assertThat(DeskInboundEmail.tokenFromRecipient("desk+short@mail.example.com", "desk", "mail.example.com")).isNull();
        assertThat(DeskInboundEmail.tokenFromRecipient("desk@mail.example.com", "desk", "mail.example.com")).isNull();
        assertThat(DeskInboundEmail.tokenFromRecipient(null, "desk", "mail.example.com")).isNull();
        assertThat(DeskInboundEmail.tokenFromRecipient("desk+" + TOKEN + "@mail.example.com", "desk", "")).isNull();
    }

    @Test
    void automaticMessagesAreRecognised() {
        assertThat(DeskInboundEmail.isAutomatic("Re: help", "auto-replied", null)).isTrue();
        assertThat(DeskInboundEmail.isAutomatic("Re: help", "no", null)).isFalse();
        assertThat(DeskInboundEmail.isAutomatic("Re: help", null, "bulk")).isTrue();
        assertThat(DeskInboundEmail.isAutomatic("Automatic reply: help", null, null)).isTrue();
        assertThat(DeskInboundEmail.isAutomatic("Out of office until Monday", null, null)).isTrue();
        assertThat(DeskInboundEmail.isAutomatic("Undeliverable: Update on your ticket", null, null)).isTrue();
        assertThat(DeskInboundEmail.isAutomatic("Re: Update on your ticket", null, null)).isFalse();
    }

    @Test
    void quotedHistoryAndSignaturesAreDropped() {
        String raw = "Thanks, that did not fix it.\nStill broken after restart.\n\nOn Tue, 1 Dec 2026 at 10:00, Support <desk@x.com> wrote:\n> Please restart\n> the router\n";
        assertThat(DeskInboundEmail.newText(raw)).isEqualTo("Thanks, that did not fix it.\nStill broken after restart.");
        assertThat(DeskInboundEmail.newText("Hello\n-----Original Message-----\nFrom: a\nOld text")).isEqualTo("Hello");
        assertThat(DeskInboundEmail.newText("Hello\n--\nJohn Smith\n0821234567")).isEqualTo("Hello");
        assertThat(DeskInboundEmail.newText("Reply here\n\nFrom: Support\nSent: Tuesday\nTo: me\nSubject: x\nold")).isEqualTo("Reply here");
        assertThat(DeskInboundEmail.newText("> only quoted\n> text")).isEmpty();
        assertThat(DeskInboundEmail.newText(null)).isEmpty();
    }

    @Test
    void aLineThatMerelyStartsWithFromIsKept() {
        assertThat(DeskInboundEmail.newText("From: the look of it the printer is dead\nPlease help")).contains("Please help");
    }

    @Test
    void longRepliesAreCut() {
        assertThat(DeskInboundEmail.newText("x".repeat(20000))).hasSize(DeskInboundEmail.MAX_BODY);
    }

    @Test
    void authorNameFallsBackToTheAddress() {
        assertThat(DeskInboundEmail.authorName("Ann Smith", "ann@x.com")).isEqualTo("Ann Smith");
        assertThat(DeskInboundEmail.authorName(" ", "ann@x.com")).isEqualTo("ann");
        assertThat(DeskInboundEmail.authorName(null, null)).isEqualTo("Customer");
        assertThat(DeskInboundEmail.authorName("Ann\r\nSmith", null)).isEqualTo("Ann Smith");
    }
}
