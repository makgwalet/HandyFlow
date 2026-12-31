package za.co.handyflow.platform.warehousing.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.warehousing.domain.model.WhseClient;
import za.co.handyflow.platform.warehousing.domain.model.WhsePortalAccessGrant;
import za.co.handyflow.platform.warehousing.domain.repository.*;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Portal client isolation: a signed-in portal user can read a client's data only through an active grant for that exact
 * client. Without one every data method refuses with 403 and touches no data repository.
 */
class WhsePortalIsolationTest {

    private final WhsePortalAccessGrantRepository grants = mock(WhsePortalAccessGrantRepository.class);
    private final WhseClientRepository clients = mock(WhseClientRepository.class);
    private final WhseInventoryRepository inventory = mock(WhseInventoryRepository.class);
    private final WhseInboundShipmentRepository shipments = mock(WhseInboundShipmentRepository.class);
    private final WhseOutboundOrderRepository orders = mock(WhseOutboundOrderRepository.class);
    private final WhseBillingInvoiceRepository invoices = mock(WhseBillingInvoiceRepository.class);

    private WhsePortalDataService service() {
        return new WhsePortalDataService(grants, clients, inventory, org.mockito.Mockito.mock(za.co.handyflow.platform.warehousing.domain.repository.WhseItemRepository.class), shipments, orders, invoices);
    }

    private void assertForbidden(Runnable call) {
        HandyFlowException e = assertThrows(HandyFlowException.class, call::run);
        assertEquals(HttpStatus.FORBIDDEN, e.getStatus());
        assertEquals("NO_ACCESS", e.getErrorCode());
    }

    private void assertNoDataTouched() {
        verifyNoInteractions(inventory, shipments, orders, invoices);
    }

    @Test
    @DisplayName("a portal user with no grant for the client is refused on every data call")
    void noGrantIsRefusedEverywhere() {
        UUID user = UUID.randomUUID(), client = UUID.randomUUID();
        when(grants.findActiveGrant(user, client)).thenReturn(Optional.empty());
        WhsePortalDataService s = service();

        assertForbidden(() -> s.getMyInventory(user, client));
        assertForbidden(() -> s.getMyInboundShipments(user, client));
        assertForbidden(() -> s.getMyOutboundOrders(user, client));
        assertForbidden(() -> s.getMyBillingInvoices(user, client));
        assertNoDataTouched();
    }

    @Test
    @DisplayName("a grant for client A does not open client B")
    void grantForOneClientDoesNotOpenAnother() {
        UUID user = UUID.randomUUID(), clientA = UUID.randomUUID(), clientB = UUID.randomUUID();
        when(grants.findActiveGrant(user, clientA)).thenReturn(Optional.of(mock(WhsePortalAccessGrant.class)));
        when(grants.findActiveGrant(user, clientB)).thenReturn(Optional.empty());
        WhsePortalDataService s = service();

        assertForbidden(() -> s.getMyInventory(user, clientB));
        assertForbidden(() -> s.getMyInboundShipments(user, clientB));
        assertForbidden(() -> s.getMyOutboundOrders(user, clientB));
        assertForbidden(() -> s.getMyBillingInvoices(user, clientB));
        verify(grants, times(4)).findActiveGrant(user, clientB);
        assertNoDataTouched();
    }

    @Test
    @DisplayName("another portal user's grant does not open this client")
    void anotherUsersGrantDoesNotCount() {
        UUID owner = UUID.randomUUID(), stranger = UUID.randomUUID(), client = UUID.randomUUID();
        when(grants.findActiveGrant(owner, client)).thenReturn(Optional.of(mock(WhsePortalAccessGrant.class)));
        when(grants.findActiveGrant(stranger, client)).thenReturn(Optional.empty());

        assertForbidden(() -> service().getMyInventory(stranger, client));
        assertNoDataTouched();
    }

    @Test
    @DisplayName("with a grant, data is read only for that client and its own tenant")
    void grantedReadsAreScopedToTheClientAndTenant() {
        UUID user = UUID.randomUUID(), client = UUID.randomUUID(), tenant = UUID.randomUUID();
        when(grants.findActiveGrant(user, client)).thenReturn(Optional.of(mock(WhsePortalAccessGrant.class)));
        WhseClient c = mock(WhseClient.class);
        when(c.getTenantId()).thenReturn(tenant);
        when(clients.findById(client)).thenReturn(Optional.of(c));
        when(inventory.findAllForClient(tenant, client)).thenReturn(List.of());

        assertTrue(service().getMyInventory(user, client).isEmpty());

        verify(inventory).findAllForClient(tenant, client);
        verifyNoMoreInteractions(inventory);
    }

    @Test
    @DisplayName("the client list holds only the clients the user holds an active grant for")
    void clientListFollowsGrants() {
        UUID user = UUID.randomUUID(), granted = UUID.randomUUID();
        WhsePortalAccessGrant g = mock(WhsePortalAccessGrant.class);
        when(g.getClientId()).thenReturn(granted);
        when(grants.findActiveGrantsForUser(user)).thenReturn(List.of(g));
        WhseClient c = mock(WhseClient.class);
        when(c.getId()).thenReturn(granted);
        when(c.getTradingName()).thenReturn("Granted Co");
        when(clients.findById(granted)).thenReturn(Optional.of(c));

        var list = service().getMyClients(user);

        assertEquals(1, list.size());
        verify(clients, times(1)).findById(any());
        assertNoDataTouched();
    }
}
