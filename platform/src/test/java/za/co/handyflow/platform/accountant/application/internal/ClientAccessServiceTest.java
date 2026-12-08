package za.co.handyflow.platform.accountant.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** The access check must confirm the client belongs to the caller's company, even for staff who see every client. */
class ClientAccessServiceTest {

    private final TenantId tenant = TenantId.generate();
    private final UUID client = UUID.randomUUID();

    private ClientAccessService service(boolean inTenant, boolean seesAll) {
        return new ClientAccessService(null) {
            @Override boolean inTenant(TenantId t, UUID c) { return inTenant; }
            @Override public boolean seesAll() { return seesAll; }
        };
    }

    @Test void aClientOfAnotherCompanyIsNotFoundEvenForSomeoneWhoSeesAllClients() {
        assertThrows(ResourceNotFoundException.class, () -> service(false, true).require(tenant, client));
    }

    @Test void aClientOfThisCompanyIsAllowedForSomeoneWhoSeesAllClients() {
        assertDoesNotThrow(() -> service(true, true).require(tenant, client));
    }

    @Test void aMissingClientIdIsNotFound() {
        ClientAccessService real = new ClientAccessService(null);
        assertThrows(ResourceNotFoundException.class, () -> real.require(tenant, null));
    }
}
