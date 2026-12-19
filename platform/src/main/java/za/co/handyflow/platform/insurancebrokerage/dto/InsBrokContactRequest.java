package za.co.handyflow.platform.insurancebrokerage.dto;

/** A person around a client. No identity number is kept. Leave a flag out to mean no. */
public record InsBrokContactRequest(String fullName, String role, String email, String phone, String preferredChannel,
                                    Boolean primary, Boolean authorisedToInstruct, String notes) {}
