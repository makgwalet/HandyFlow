package za.co.handyflow.platform.fuel.application.internal;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import za.co.handyflow.platform.fuel.dto.CompleteDeliveryRequest;
import za.co.handyflow.platform.fuel.dto.DeliveryExceptionDtos.FailedAttemptRequest;
import za.co.handyflow.platform.fuel.dto.DeliveryResponse;
import za.co.handyflow.platform.fuel.dto.EvidenceFileDtos.Upload;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.SyncHandler.File;
import za.co.handyflow.platform.shared.SyncHandler.Item;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class FuelDriverSyncTest {

    static final TenantId T = TenantId.of(UUID.randomUUID());
    static final UUID DRIVER = UUID.randomUUID(), LOAD = UUID.randomUUID();

    final FuelTransportService transport = mock(FuelTransportService.class);
    final FuelDeliveryExceptionService attempts = mock(FuelDeliveryExceptionService.class);
    final FuelEvidenceFileService evidence = mock(FuelEvidenceFileService.class);
    final ObjectMapper json = new ObjectMapper().findAndRegisterModules().disable(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
    FuelDriverSync sync;

    @BeforeEach void setUp() { sync = new FuelDriverSync(transport, attempts, evidence, Validation.buildDefaultValidatorFactory().getValidator(), json); }

    private Item item(String type, String payload, File file) throws Exception { return new Item(T, DRIVER, UUID.randomUUID(), type, json.readTree(payload), Instant.now(), file); }
    private static String load(String rest) { return "{\"loadId\":\"" + LOAD + "\"" + rest + "}"; }

    @Test @DisplayName("A delivery goes to the same service as with signal, under the driver and with the ID of the item")
    void complete() throws Exception {
        Item i = item("LOAD_COMPLETE", load(",\"body\":{\"litresDelivered\":1000,\"receiverName\":\"Anele\",\"clientRequestId\":\"" + UUID.randomUUID() + "\"}"), null);
        sync.apply(i);
        ArgumentCaptor<CompleteDeliveryRequest> sent = ArgumentCaptor.forClass(CompleteDeliveryRequest.class);
        verify(transport).myComplete(eq(T), eq(DRIVER), eq(LOAD), sent.capture());
        assertEquals(i.id(), sent.getValue().clientRequestId());
        assertEquals(0, new BigDecimal("1000").compareTo(sent.getValue().litresDelivered()));
    }

    @Test @DisplayName("The checks of the endpoint hold here too")
    void checks() throws Exception {
        Item none = item("LOAD_COMPLETE", load(",\"body\":{\"litresDelivered\":0}"), null), empty = item("LOAD_COMPLETE", load(""), null), reason = item("LOAD_FAILED", load(",\"body\":{}"), null), where = item("LOAD_START", "{}", null);
        assertThrows(ConstraintViolationException.class, () -> sync.apply(none));
        assertThrows(IllegalArgumentException.class, () -> sync.apply(empty));
        assertThrows(ConstraintViolationException.class, () -> sync.apply(reason));
        assertThrows(IllegalArgumentException.class, () -> sync.apply(where));
        verify(transport, never()).myComplete(any(), any(), any(), any());
    }

    @Test @DisplayName("Starting a load that is on the road with this driver already changes nothing")
    void start() throws Exception {
        sync.apply(item("LOAD_START", load(""), null));
        verify(transport).myDispatch(T, DRIVER, LOAD);
        DeliveryResponse onTheRoad = mock(DeliveryResponse.class);
        when(onTheRoad.id()).thenReturn(LOAD); when(onTheRoad.status()).thenReturn("IN_TRANSIT");
        when(transport.myLoads(T, DRIVER)).thenReturn(List.of(onTheRoad));
        sync.apply(item("LOAD_START", load(""), null));
        verify(transport, times(1)).myDispatch(any(), any(), any());
    }

    @Test @DisplayName("A failed delivery and a photo")
    void others() throws Exception {
        Item f = item("LOAD_FAILED", load(",\"body\":{\"reasonCode\":\"SITE_CLOSED\"}"), null), p = item("LOAD_PHOTO", load(",\"kind\":\"SIGNATURE\",\"note\":null"), new File("s.png", "image/png", new byte[]{1}));
        sync.apply(f); sync.apply(p);
        ArgumentCaptor<FailedAttemptRequest> a = ArgumentCaptor.forClass(FailedAttemptRequest.class);
        verify(attempts).recordAsDriver(eq(T), eq(DRIVER), eq(LOAD), a.capture());
        assertEquals(f.id(), a.getValue().clientRequestId());
        ArgumentCaptor<Upload> u = ArgumentCaptor.forClass(Upload.class);
        verify(evidence).addAsDriver(eq(T), eq(DRIVER), eq(LOAD), u.capture());
        assertEquals("SIGNATURE", u.getValue().kind()); assertEquals(p.id(), u.getValue().clientRequestId()); assertNull(u.getValue().note());
    }
}
