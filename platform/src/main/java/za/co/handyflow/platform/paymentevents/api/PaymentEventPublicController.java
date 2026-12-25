package za.co.handyflow.platform.paymentevents.api;

import io.swagger.v3.oas.annotations.Hidden;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import za.co.handyflow.platform.paymentevents.application.internal.PaymentEventIntakeService;
import za.co.handyflow.platform.paymentevents.config.PaymentEventProperties;
import za.co.handyflow.platform.paymentevents.domain.rules.PaymentEventRules;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;

/**
 * PUBLIC receiver for payment notifications (patch 1017): no login and no company in the session. The token in the address picks the
 * endpoint and the signature proves the sender; the company is never read from the body.
 *
 * <p>Off by default: while {@code handyflow.payment-events.public-enabled} is false every call is answered 404 and nothing is read or stored.
 * It only stores and checks; nothing is matched, paid, refunded or posted.
 *
 * <p>*** SECURITY CONFIG NEEDED *** SecurityConfig lists /api/v1/public/payment-events/** as public and RateLimitFilter limits it per client
 * (PublicPathsPinnedTest checks both). The signature covers the exact bytes, so no filter may rewrite the body in front of it.
 *
 * <p>Answers carry no body and never say why a call was refused: 404 unknown address or switched off, 401 not genuine, 400 genuine but unreadable,
 * 413 too large, 200 stored or already seen (a repeat or a contradicting copy is also 200, so the provider stops retrying; the queue shows the conflict).
 */
@Hidden
@RestController
@RequestMapping("/api/v1/public/payment-events")
@RequiredArgsConstructor
public class PaymentEventPublicController {

    private final PaymentEventIntakeService intake;
    private final PaymentEventProperties properties;

    @PostMapping("/{token}")
    public ResponseEntity<Void> receive(@PathVariable String token, @RequestHeader Map<String, String> headers, @RequestBody(required = false) byte[] body) {
        if (!properties.isPublicEnabled()) return ResponseEntity.notFound().build();
        if (body == null || body.length > PaymentEventRules.MAX_BODY_CHARS) return ResponseEntity.status(413).build();
        PaymentEventIntakeService.Received r = intake.receive(token, headers, new String(body, StandardCharsets.UTF_8), Instant.now());
        return switch (r.result()) {
            case STORED, DUPLICATE, CONTRADICTORY -> ResponseEntity.ok().build();
            case REJECTED -> ResponseEntity.status(401).build();
            case UNREADABLE -> ResponseEntity.badRequest().build();
            case UNKNOWN_ENDPOINT -> ResponseEntity.notFound().build();
        };
    }
}
