package za.co.handyflow.platform.creative.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * What a client sees. It carries no internal notes, costs, margins, time entries, tasks or staff names. {@code quote} shows the total only.
 * {@code comments} is empty unless the company turned the history on.
 */
public record PublicPortalResponse(String company, String reference, String title, String clientName, String status, LocalDate dueDate, int progressPercent,
                                   List<Milestone> milestones, Revisions revisions, List<Proof> proofs, List<Delivery> deliveries, Quote quote, Invoice invoice,
                                   boolean actionsEnabled, List<Comment> comments, Instant linkExpiresAt) {

    public record Milestone(String title, LocalDate dueDate, String status) {}

    /** {@code included} and {@code remaining} are empty when the quote did not say how many revisions are included. */
    public record Revisions(Integer included, int used, Integer remaining) {}

    public record Proof(UUID id, int version, String title, String fileName, String contentType, String status, Instant uploadedAt, boolean canDecide) {}

    public record Delivery(String title, Instant expiresAt, String url, List<File> files) {}

    public record File(String name, Long size) {}

    public record Quote(String number, String status, BigDecimal total, String url) {}

    public record Invoice(String number, String status, BigDecimal total) {}

    public record Comment(int proofVersion, String author, boolean fromStudio, String text, Instant at) {}
}
