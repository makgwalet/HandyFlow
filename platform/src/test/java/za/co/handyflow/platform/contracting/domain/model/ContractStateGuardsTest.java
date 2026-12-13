package za.co.handyflow.platform.contracting.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.TenantId;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** A contract only moves along its real path: nothing declined, withdrawn or ended is "signed", only a signed contract expires. */
class ContractStateGuardsTest {
    private Contract sent() {
        Contract c = Contract.create(TenantId.generate(), "CON-1", "T", "SERVICE", "<p>x</p>", null, UUID.randomUUID());
        c.send();
        return c;
    }

    @Test
    void declinedAndWithdrawnContractsCannotBeMarkedSigned() {
        Contract declined = sent(); declined.decline();
        assertThrows(IllegalStateException.class, declined::markSigned);
        Contract withdrawn = sent(); withdrawn.withdraw();
        assertThrows(IllegalStateException.class, withdrawn::markSigned);
    }

    @Test
    void signedContractCannotBeSignedAgainAndOnlySignedOnesExpire() {
        Contract c = sent();
        assertThrows(IllegalStateException.class, c::expire);
        c.markSigned();
        assertThrows(IllegalStateException.class, c::markSigned);
        c.expire();
        assertEquals("EXPIRED", c.getStatus());
    }

    @Test
    void declineOnlyFromSentAndBothDeclinedAndWithdrawnCanBeRevised() {
        Contract draft = Contract.create(TenantId.generate(), "CON-2", "T", "SERVICE", "<p>x</p>", null, UUID.randomUUID());
        assertThrows(IllegalStateException.class, draft::decline);
        Contract c = sent(); c.decline();
        assertTrue(c.isDeclined());
        assertTrue(c.isRevisable());
        assertThrows(IllegalStateException.class, c::decline);
    }

    @Test
    void contractBeingPreparedCannotBeArchived() {
        assertThrows(IllegalStateException.class, () -> sent().archive());
    }

    @Test
    void currencyIsOnlyChangeableInADraft() {
        Contract c = sent();
        assertThrows(IllegalStateException.class, () -> c.setCurrency("USD"));
        Contract d = Contract.create(TenantId.generate(), "CON-3", "T", "SERVICE", "<p>x</p>", null, UUID.randomUUID());
        d.setCurrency("eur");
        assertEquals("EUR", d.getCurrency());
    }
}
