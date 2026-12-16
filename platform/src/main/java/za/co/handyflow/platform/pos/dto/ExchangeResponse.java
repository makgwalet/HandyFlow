package za.co.handyflow.platform.pos.dto;

import java.math.BigDecimal;
import java.util.UUID;

/** {@code customerPays} is zero when the exchange is even. */
public record ExchangeResponse(UUID exchangeId, BigDecimal returnedTotal, BigDecimal newTotal, BigDecimal customerPays,
                               TransactionResponse refund, TransactionResponse sale) {}
