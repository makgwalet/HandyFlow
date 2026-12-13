package za.co.handyflow.platform.contracting.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * The public answer to "is this contract copy genuine?". Deliberately small: no terms, contact details or identity numbers.
 * {@code textFingerprint} is the SHA-256 printed on the certificate; {@code executedFileSha256} lets a holder check their PDF file.
 */
public record ContractVerificationView(String contractNumber, String title, String status, boolean recordDisposed,
                                       Instant sentAt, Instant signedAt, Instant terminatedAt, LocalDate endDate,
                                       List<String> parties, String textFingerprint, String executedFileSha256, String code) {}
