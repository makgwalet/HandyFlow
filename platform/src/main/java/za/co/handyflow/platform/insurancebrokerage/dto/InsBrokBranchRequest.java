package za.co.handyflow.platform.insurancebrokerage.dto;

import java.util.UUID;

/** Puts a client or a person in a branch, or takes them out of it when the id is empty. */
public record InsBrokBranchRequest(UUID branchLabelId) {}
