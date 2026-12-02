package za.co.handyflow.platform.desk.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.desk.dto.CreateTicketRequest;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PublicTicketIntakeTest {

    private static CreateTicketRequest req(String name, String email, String subject, String desc) {
        return new CreateTicketRequest("INTERNAL", name, email, "0821234567", UUID.randomUUID(), subject, desc,
                UUID.randomUUID(), "URGENT", UUID.randomUUID());
    }

    @Test void anonymousCallerCannotChooseChannelPriorityAssigneeOrCustomer() {
        CreateTicketRequest in = req("Ann", "ann@example.com", "Printer", "It is broken");
        CreateTicketRequest out = PublicTicketIntake.sanitise(in);
        assertThat(out.channel()).isEqualTo("HELPDESK");
        assertThat(out.priority()).isEqualTo("NORMAL");
        assertThat(out.assignedTo()).isNull();
        assertThat(out.customerId()).isNull();
        assertThat(out.categoryId()).isEqualTo(in.categoryId());
        assertThat(out.requesterName()).isEqualTo("Ann");
    }

    @Test void textIsTrimmedAndLineBreaksRemovedFromSingleLineFields() {
        CreateTicketRequest out = PublicTicketIntake.sanitise(req("  Ann\r\nBcc: x ", "ann@example.com", " Hi\nthere ", "line1\nline2"));
        assertThat(out.requesterName()).isEqualTo("Ann Bcc: x");
        assertThat(out.subject()).isEqualTo("Hi there");
        assertThat(out.description()).isEqualTo("line1\nline2");
    }

    @Test void blankRequiredFieldsAreRefused() {
        assertThatThrownBy(() -> PublicTicketIntake.sanitise(req(" ", null, "S", "D"))).isInstanceOf(HandyFlowException.class);
        assertThatThrownBy(() -> PublicTicketIntake.sanitise(req("A", null, "", "D"))).isInstanceOf(HandyFlowException.class);
        assertThatThrownBy(() -> PublicTicketIntake.sanitise(req("A", null, "S", "  "))).isInstanceOf(HandyFlowException.class);
    }

    @Test void badEmailAndOverlongTextAreRefused() {
        assertThatThrownBy(() -> PublicTicketIntake.sanitise(req("A", "not-an-email", "S", "D"))).isInstanceOf(HandyFlowException.class);
        assertThatThrownBy(() -> PublicTicketIntake.sanitise(req("A", "a@b\"c.com", "S", "D"))).isInstanceOf(HandyFlowException.class);
        assertThatThrownBy(() -> PublicTicketIntake.sanitise(req("A", null, "x".repeat(201), "D"))).isInstanceOf(HandyFlowException.class);
        assertThatThrownBy(() -> PublicTicketIntake.sanitise(req("A", null, "S", "x".repeat(10_001)))).isInstanceOf(HandyFlowException.class);
    }

    @Test void emailIsOptional() {
        assertThat(PublicTicketIntake.sanitise(req("A", " ", "S", "D")).requesterEmail()).isNull();
    }

    @Test void replyBodyAndAuthor() {
        assertThat(PublicTicketIntake.replyBody("  hello ")).isEqualTo("hello");
        assertThatThrownBy(() -> PublicTicketIntake.replyBody("  ")).isInstanceOf(HandyFlowException.class);
        assertThatThrownBy(() -> PublicTicketIntake.replyBody("x".repeat(10_001))).isInstanceOf(HandyFlowException.class);
        assertThat(PublicTicketIntake.replyAuthor(null)).isEqualTo("Customer");
        assertThat(PublicTicketIntake.replyAuthor("  ")).isEqualTo("Customer");
        assertThat(PublicTicketIntake.replyAuthor("Bob")).isEqualTo("Bob");
    }
}
