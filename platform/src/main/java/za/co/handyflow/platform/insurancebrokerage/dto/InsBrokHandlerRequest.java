package za.co.handyflow.platform.insurancebrokerage.dto;

import java.util.UUID;

/** Who looks after a complaint. Null removes the handler. */
public record InsBrokHandlerRequest(UUID handlerUserId) {}
