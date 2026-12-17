package za.co.handyflow.platform.pos.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Shapes for gift cards (G3). No response ever carries a stored code or hash; the full code appears once, in {@link Issued}, when a card is made. */
public final class PosCardDtos {
    private PosCardDtos() {}

    public record Settings(boolean enabled, Integer lockFailures, Integer lockMinutes, BigDecimal maxSingle, BigDecimal maxDaily, Integer expiryMonths) {}

    public record CardView(UUID id, String kind, String maskedCode, String status, BigDecimal faceValue, BigDecimal balance,
                           Instant expiresAt, UUID customerId, Instant issuedAt, Instant activatedAt, boolean spendable, String problem) {}

    public record EntryView(String type, BigDecimal amount, String reason, String by, Instant at) {}

    public record CardDetail(CardView card, List<EntryView> entries) {}

    /** Returned once at issue. {@code code} is the only time the whole code leaves the server. */
    public record Issued(CardView card, String code) {}

    public record LookupRequest(String code) {}

    public record CancelRequest(String reason) {}

    /** Sell a card. CASH needs amountTendered; CARD and EFT need a reference. clientKey makes a retry find the first sale. */
    public record SellRequest(BigDecimal amount, String paymentMethod, BigDecimal amountTendered, String reference, UUID customerId, String clientKey) {}

    /** {@code code} is null on a repeat of the same clientKey: the code is shown only once, at the first sale. */
    public record Sold(CardView card, String code, BigDecimal change, boolean repeat) {}

    /** {@code code} is null when the credit was already issued for this refund: the code is shown only the first time. */
    public record StoreCredit(CardView card, String code, boolean repeat) {}
}
