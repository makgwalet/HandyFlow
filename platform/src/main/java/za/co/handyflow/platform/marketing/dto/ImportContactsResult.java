package za.co.handyflow.platform.marketing.dto;

import java.util.List;
import java.util.UUID;

/** @param leftOut each address of the file that was not taken, once, with the reason: a suppression reason, or INVALID */
public record ImportContactsResult(UUID importId, int rows, int imported, List<LeftOut> leftOut) {

    public static final String INVALID = "INVALID";

    public record LeftOut(String email, String reason) {}
}
