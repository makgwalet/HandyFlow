package za.co.handyflow.platform.payments.api;

import io.swagger.v3.oas.annotations.Hidden;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import za.co.handyflow.platform.payments.application.internal.PaymentEvents;

import java.util.Map;

/**
 * PUBLIC: where the provider sends its notifications to HandyFlow's own account. No sign-in; the signature over the exact bytes proves the sender, so no
 * filter may rewrite the body. Answers have no body: 404 when payments are off, 401 when not genuine, 413 when too large, 200 when stored or seen before.
 *
 * *** SECURITY CONFIG NEEDED *** /api/v1/public/provider-payments/** is public in SecurityConfig and limited in RateLimitFilter (PublicPathsPinnedTest).
 */
@Hidden
@RestController
@RequestMapping("/api/v1/public/provider-payments")
@RequiredArgsConstructor
public class PaymentEventsPublicController {

    static final int MAX_BYTES = 262_144;

    private final PaymentEvents events;

    @PostMapping("/{provider}")
    public ResponseEntity<Void> receive(@PathVariable String provider, @RequestHeader Map<String, String> headers, @RequestBody(required = false) byte[] body) {
        if (body == null || body.length > MAX_BYTES) return ResponseEntity.status(413).build();
        return switch (events.receive(provider, headers, body)) {
            case STORED, REPEAT -> ResponseEntity.ok().build();
            case NOT_GENUINE -> ResponseEntity.status(401).build();
            case OFF -> ResponseEntity.notFound().build();
        };
    }
}
