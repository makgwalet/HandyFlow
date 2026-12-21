package za.co.handyflow.platform.complianceservices.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import za.co.handyflow.platform.complianceservices.domain.model.ComplianceClient;
import za.co.handyflow.platform.complianceservices.domain.repository.ComplianceClientRepository;
import za.co.handyflow.platform.crm.CrmCustomerCreator;
import za.co.handyflow.platform.crm.CrmFacade;
import za.co.handyflow.platform.crm.CustomerSummary;
import za.co.handyflow.platform.shared.ConflictException;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ComplianceClientCustomerServiceTest {

    private static final TenantId TENANT = TenantId.generate();
    private static final UUID ME = UUID.randomUUID();

    @Mock ComplianceClientRepository clients;
    @Mock CrmFacade crm;
    @Mock CrmCustomerCreator creator;

    ComplianceClientCustomerService service;
    ComplianceClient client;

    @BeforeEach
    void setUp() {
        service = new ComplianceClientCustomerService(clients, crm, creator);
        client = ComplianceClient.create(TENANT, "Mokoena Trading", null, "info@mokoena.co.za", "011 555 0101", null, ME);
        when(clients.findByIdForTenant(TENANT, client.getId())).thenReturn(Optional.of(client));
    }

    private static CustomerSummary summary() {
        return new CustomerSummary(UUID.randomUUID(), "Mokoena Trading", null, null, null, Map.of(), null, null);
    }

    @Test
    @DisplayName("Adding the client to CRM creates the customer from the client's own details and links it")
    void createsAndLinks() {
        UUID customerId = UUID.randomUUID();
        when(creator.createCustomer(TENANT, "Mokoena Trading", "info@mokoena.co.za", "011 555 0101")).thenReturn(customerId);
        var r = service.createAndLink(TENANT, client.getId(), ME);
        assertThat(r.customerId()).isEqualTo(customerId);
        assertThat(client.getCrmCustomerId()).isEqualTo(customerId);
        verify(clients).save(client);
    }

    @Test
    @DisplayName("When CRM already has that customer, the client stays unlinked and the message says to link instead")
    void duplicate() {
        when(creator.createCustomer(TENANT, "Mokoena Trading", "info@mokoena.co.za", "011 555 0101")).thenThrow(new ConflictException("A customer with email 'info@mokoena.co.za' already exists"));
        assertThatThrownBy(() -> service.createAndLink(TENANT, client.getId(), ME)).isInstanceOf(HandyFlowException.class).hasMessageContaining("Link this client");
        assertThat(client.getCrmCustomerId()).isNull();
        verify(clients, never()).save(client);
    }

    @Test
    @DisplayName("Linking to an existing customer checks it exists and is not already another client's")
    void links() {
        UUID customerId = UUID.randomUUID();
        when(crm.findCustomerById(TENANT, customerId)).thenReturn(Optional.of(summary()));
        when(clients.findByCrmCustomerId(TENANT, customerId)).thenReturn(Optional.empty());
        service.link(TENANT, client.getId(), customerId, ME);
        assertThat(client.getCrmCustomerId()).isEqualTo(customerId);
    }

    @Test
    @DisplayName("Linking is refused for a customer that does not exist, or one that belongs to another client")
    void linkRefused() {
        UUID missing = UUID.randomUUID(), taken = UUID.randomUUID();
        when(crm.findCustomerById(TENANT, missing)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.link(TENANT, client.getId(), missing, ME)).hasMessageContaining("No customer");
        when(crm.findCustomerById(TENANT, taken)).thenReturn(Optional.of(summary()));
        when(clients.findByCrmCustomerId(TENANT, taken)).thenReturn(Optional.of(ComplianceClient.create(TENANT, "Other Client", taken, null, null, null, ME)));
        assertThatThrownBy(() -> service.link(TENANT, client.getId(), taken, ME)).hasMessageContaining("Other Client");
        assertThat(client.getCrmCustomerId()).isNull();
    }

    @Test
    @DisplayName("A client that is already linked cannot be linked or created again")
    void alreadyLinked() {
        client.linkCrmCustomer(UUID.randomUUID(), ME);
        assertThatThrownBy(() -> service.createAndLink(TENANT, client.getId(), ME)).hasMessageContaining("already linked");
        assertThatThrownBy(() -> service.link(TENANT, client.getId(), UUID.randomUUID(), ME)).hasMessageContaining("already linked");
        verify(creator, never()).createCustomer(TENANT, "Mokoena Trading", null, null);
    }
}
