package za.co.handyflow.platform.crm.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.crm.domain.model.CustomerConsent;
import za.co.handyflow.platform.crm.domain.repository.CustomerCommunicationRepository;
import za.co.handyflow.platform.crm.domain.repository.CustomerConsentRepository;
import za.co.handyflow.platform.crm.domain.repository.CustomerRepository;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The facade's consent check for other modules (POS loyalty): only a live consent that lists the purpose counts. */
class CrmFacadeImplConsentTest {

    private final CustomerRepository customers = mock(CustomerRepository.class);
    private final CustomerConsentRepository consents = mock(CustomerConsentRepository.class);
    private final CrmFacadeImpl facade = new CrmFacadeImpl(customers, consents, mock(CustomerCommunicationRepository.class));
    private final TenantId tenant = TenantId.generate();
    private final UUID customer = UUID.randomUUID(), consentId = UUID.randomUUID();

    private CustomerConsent consent(boolean active, boolean expired, String... purposes) {
        CustomerConsent c = mock(CustomerConsent.class);
        when(c.getId()).thenReturn(consentId); when(c.isActive()).thenReturn(active); when(c.isExpired()).thenReturn(expired); when(c.getPurposes()).thenReturn(purposes);
        when(consents.findActiveByCustomer(tenant, customer)).thenReturn(Optional.of(c));
        return c;
    }

    @Test void aLiveConsentThatListsThePurposeCounts() {
        consent(true, false, "SERVICE_DELIVERY", "loyalty");
        assertThat(facade.activeConsentFor(tenant, customer, "LOYALTY")).contains(consentId);        // case ignored
    }

    @Test void aWithdrawnExpiredOrWrongPurposeConsentDoesNot() {
        consent(false, false, "LOYALTY");
        assertThat(facade.activeConsentFor(tenant, customer, "LOYALTY")).isEmpty();
        consent(true, true, "LOYALTY");
        assertThat(facade.activeConsentFor(tenant, customer, "LOYALTY")).isEmpty();
        consent(true, false, "MARKETING");
        assertThat(facade.activeConsentFor(tenant, customer, "LOYALTY")).isEmpty();
        consent(true, false, (String[]) null);
        assertThat(facade.activeConsentFor(tenant, customer, "LOYALTY")).isEmpty();
    }

    @Test void noConsentOnFileOrNoPurposeGivesNothing() {
        when(consents.findActiveByCustomer(tenant, customer)).thenReturn(Optional.empty());
        assertThat(facade.activeConsentFor(tenant, customer, "LOYALTY")).isEmpty();
        assertThat(facade.activeConsentFor(tenant, customer, " ")).isEmpty();
        assertThat(facade.activeConsentFor(tenant, customer, null)).isEmpty();
    }
}
