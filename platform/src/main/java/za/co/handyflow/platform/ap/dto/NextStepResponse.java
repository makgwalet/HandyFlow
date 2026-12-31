package za.co.handyflow.platform.ap.dto;

import java.util.List;

/**
 * What happens next with a bill or a payment batch, and who may do it.
 *
 * @param action    APPROVE, CORRECT, AGREE_CANCEL, PAY, RELEASE, CONFIRM, or NONE
 * @param people    the names of the people who may do it now
 * @param you       the person who asks is one of them
 * @param exception allowed only because nobody else can do it; it is recorded
 * @param problem   what else has to be put right first, or null
 */
public record NextStepResponse(String action, List<String> people, boolean you, boolean exception, String problem) {}
