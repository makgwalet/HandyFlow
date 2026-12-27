package za.co.handyflow.platform.identity.dto.response;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** One person in a list. Without permissions: those are on the person's own page. */
public record UserListItem(UUID id, String email, String firstName, String lastName, String phone, String jobTitle, String department, String status, List<String> roles, Instant createdAt) {}
