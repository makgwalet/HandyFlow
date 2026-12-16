package za.co.handyflow.platform.crm.application.internal;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;
import za.co.handyflow.platform.crm.CustomerSummary;
import za.co.handyflow.platform.crm.domain.model.Customer;
import za.co.handyflow.platform.crm.domain.repository.CustomerCommunicationRepository;
import za.co.handyflow.platform.crm.domain.repository.CustomerConsentRepository;
import za.co.handyflow.platform.crm.domain.repository.CustomerRepository;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The till's customer type-ahead (phase 3, C1). */
@ExtendWith(MockitoExtension.class)
class CrmFacadeImplSearchTest {

    @Mock private CustomerRepository customerRepository;
    @Mock private CustomerConsentRepository customerConsentRepository;
    @Mock private CustomerCommunicationRepository communicationRepository;

    private final TenantId tenant = TenantId.generate();

    private CrmFacadeImpl facade() { return new CrmFacadeImpl(customerRepository, customerConsentRepository, communicationRepository); }

    @Test
    void textUnderTwoCharactersAsksNothing() {
        assertThat(facade().searchActiveCustomers(tenant, null, 10)).isEmpty();
        assertThat(facade().searchActiveCustomers(tenant, " a ", 10)).isEmpty();
        assertThat(facade().searchActiveCustomers(tenant, "%_", 10)).isEmpty();
        verify(customerRepository, never()).searchActive(any(), any(), any());
    }

    @Test
    void likeWildcardsAreRemovedAndTheLimitIsKeptBetweenOneAndTen() {
        when(customerRepository.searchActive(any(), any(), any())).thenReturn(List.of());
        facade().searchActiveCustomers(tenant, "  Sm%it_h\\ ", 99);
        ArgumentCaptor<Pageable> page = ArgumentCaptor.forClass(Pageable.class);
        verify(customerRepository).searchActive(eq(tenant), eq("Smith"), page.capture());
        assertThat(page.getValue().getPageSize()).isEqualTo(10);

        facade().searchActiveCustomers(tenant, "Smith", 0);
        verify(customerRepository, org.mockito.Mockito.times(2)).searchActive(eq(tenant), eq("Smith"), page.capture());
        assertThat(page.getValue().getPageSize()).isEqualTo(1);
    }

    @Test
    void foundCustomersComeBackAsSummaries() {
        Customer c = mock(Customer.class);
        UUID id = UUID.randomUUID();
        when(c.getId()).thenReturn(id);
        when(c.getName()).thenReturn("Smith Hardware");
        when(c.getEmail()).thenReturn("a@b.co.za");
        when(customerRepository.searchActive(any(), any(), any())).thenReturn(List.of(c));

        List<CustomerSummary> out = facade().searchActiveCustomers(tenant, "Smi", 5);

        assertThat(out).singleElement().satisfies(s -> {
            assertThat(s.id()).isEqualTo(id);
            assertThat(s.name()).isEqualTo("Smith Hardware");
        });
    }
}
