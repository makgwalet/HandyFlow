package za.co.handyflow.platform.identity.dto.response;

import java.time.Instant;
import java.util.UUID;

public record InvitationResponse(
        UUID    id,
        String  email,
        String  firstName,
        String  lastName,
        String  jobTitle,
        String  department,
        String  roleName,
        String  status,       // PENDING | ACCEPTED | EXPIRED | CANCELLED
        Instant expiresAt,
        Instant createdAt,
        Boolean emailSent,    // set on invite and resend; null elsewhere. false = email failed, share the link another way
        Boolean hasAccount    // only when the link is opened: this address already signs in to another company
) {
    public InvitationResponse withAccount(boolean has) {
        return new InvitationResponse(id, email, firstName, lastName, jobTitle, department, roleName, status, expiresAt, createdAt, emailSent, has);
    }
}
