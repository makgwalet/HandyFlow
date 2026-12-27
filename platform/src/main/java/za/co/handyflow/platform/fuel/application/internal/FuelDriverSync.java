package za.co.handyflow.platform.fuel.application.internal;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.fuel.dto.CompleteDeliveryRequest;
import za.co.handyflow.platform.fuel.dto.DeliveryExceptionDtos.FailedAttemptRequest;
import za.co.handyflow.platform.fuel.dto.EvidenceFileDtos.Upload;
import za.co.handyflow.platform.shared.SyncHandler;

import java.util.Set;
import java.util.UUID;

/**
 * What a driver saved without signal. The services are the ones behind /fuel/driver/loads, so the rules are the same: only the driver's own loads, litres, seals,
 * proof of delivery and arrival checks. The ID of the item goes along as clientRequestId, so work that an older version of the app sent before is not done twice.
 * <p>
 * payload: {@code {"loadId": "…", "body": {…}}} with the body of the matching endpoint; for a photo {@code {"loadId", "kind", "note"}}.
 */
@Component
@RequiredArgsConstructor
public class FuelDriverSync implements SyncHandler {

    static final String START = "LOAD_START", COMPLETE = "LOAD_COMPLETE", FAILED = "LOAD_FAILED", PHOTO = "LOAD_PHOTO";

    private final FuelTransportService transport;
    private final FuelDeliveryExceptionService attempts;
    private final FuelEvidenceFileService evidence;
    private final Validator validator;
    private final ObjectMapper json;

    @Override public String app() { return FuelDriverApp.KEY; }
    @Override public Set<String> types() { return Set.of(START, COMPLETE, FAILED); }
    @Override public Set<String> fileTypes() { return Set.of(PHOTO); }

    @Override
    public void apply(Item i) {
        UUID load = load(i);
        switch (i.type()) {
            case START -> {
                // Has no request ID of its own. A load that is on the road with this driver was started already, for example by an older version of the app.
                boolean started = transport.myLoads(i.tenant(), i.person()).stream().anyMatch(l -> l.id().equals(load) && "IN_TRANSIT".equals(l.status()));
                if (!started) transport.myDispatch(i.tenant(), i.person(), load);
            }
            case COMPLETE -> transport.myComplete(i.tenant(), i.person(), load, body(i, CompleteDeliveryRequest.class));
            case FAILED -> attempts.recordAsDriver(i.tenant(), i.person(), load, body(i, FailedAttemptRequest.class));
            case PHOTO -> evidence.addAsDriver(i.tenant(), i.person(), load, new Upload(i.payload().path("kind").asText("PHOTO"), i.file().name(), i.file().bytes(), i.payload().path("note").asText(null), i.id()));
            default -> throw new IllegalArgumentException("Unknown kind of work: " + i.type());
        }
    }

    private static UUID load(Item i) {
        String id = i.payload() == null ? "" : i.payload().path("loadId").asText("");
        try { return UUID.fromString(id); } catch (IllegalArgumentException e) { throw new IllegalArgumentException("It does not say which load."); }
    }

    private <T> T body(Item i, Class<T> type) {
        if (!(i.payload().get("body") instanceof ObjectNode b)) throw new IllegalArgumentException("Nothing was filled in.");
        T out;
        try { out = json.treeToValue(b.deepCopy().put("clientRequestId", i.id().toString()), type); }
        catch (JsonProcessingException e) { throw new IllegalArgumentException("What was filled in could not be read."); }
        var wrong = validator.validate(out);
        if (!wrong.isEmpty()) throw new ConstraintViolationException(wrong);
        return out;
    }
}
