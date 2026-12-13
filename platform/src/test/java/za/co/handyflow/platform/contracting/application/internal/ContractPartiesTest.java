package za.co.handyflow.platform.contracting.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import za.co.handyflow.platform.contracting.domain.model.*;
import za.co.handyflow.platform.contracting.domain.repository.*;
import za.co.handyflow.platform.contracting.dto.AddPartyRequest;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** The signer list is fixed once a contract is sent; an unsigned signer's email or phone can be corrected and the old links die. */
@ExtendWith(MockitoExtension.class)
class ContractPartiesTest {

    @Mock ContractRepository contractRepo;
    @Mock ContractPartyRepository partyRepo;
    @Mock ContractSigningTokenRepository signingTokenRepo;
    @Mock OtpService otpService;
    @InjectMocks ContractingService service;

    TenantId tenant = TenantId.generate();
    Contract contract;
    ContractParty alice;

    @BeforeEach
    void setUp() {
        contract = Contract.create(tenant, "CON-1", "Supply agreement", "SERVICE", "<p>Body</p>", null, UUID.randomUUID());
        alice = ContractParty.create(tenant, contract.getId(), "INDIVIDUAL", "CLIENT", "Alice", "alice@example.com", "0820000001", null, 1);
        lenient().when(contractRepo.findActiveById(tenant, contract.getId())).thenReturn(Optional.of(contract));
        lenient().when(partyRepo.findByTenantAndId(tenant, alice.getId())).thenReturn(Optional.of(alice));
        lenient().when(partyRepo.findByContract(contract.getId())).thenReturn(List.of(alice));
        lenient().when(signingTokenRepo.findAllActiveByPartyId(any())).thenReturn(List.of());
    }

    private AddPartyRequest req(String name, String email, String phone) {
        return new AddPartyRequest("INDIVIDUAL", "CLIENT", name, email, phone, null, null, null);
    }

    @Test
    void partiesCanBeAddedEditedAndRemovedInADraft() {
        service.addParty(tenant, contract.getId(), req("Bob", "bob@example.com", null));
        service.updateParty(tenant, contract.getId(), alice.getId(), req("Alice B", "alice.b@example.com", "0820000009"));
        assertEquals("Alice B", alice.getFullName());
        service.removeParty(tenant, contract.getId(), alice.getId());
        verify(partyRepo).delete(alice);
    }

    @Test
    void noPartyCanBeAddedOrRemovedOnceSent() {
        contract.send();
        assertThrows(IllegalStateException.class, () -> service.addParty(tenant, contract.getId(), req("Bob", "bob@example.com", null)));
        assertThrows(IllegalStateException.class, () -> service.removeParty(tenant, contract.getId(), alice.getId()));
        verify(partyRepo, never()).save(any());
        verify(partyRepo, never()).delete(any());
    }

    @Test
    void anUnsignedSignersContactCanBeCorrectedAfterSendingAndTheirCodeIsDiscarded() {
        contract.send();
        service.updateParty(tenant, contract.getId(), alice.getId(), req("Alice", "alice.new@example.com", "0829999999"));
        assertEquals("alice.new@example.com", alice.getEmail());
        verify(otpService).invalidate(alice.getId().toString());
    }

    @Test
    void whoSignsCannotChangeAfterSendingAndASignedPartyIsNeverEdited() {
        contract.send();
        assertThrows(IllegalStateException.class, () -> service.updateParty(tenant, contract.getId(), alice.getId(), req("Someone Else", "x@example.com", null)));
        alice.markSigned("10.0.0.1", "agent");
        assertThrows(IllegalStateException.class, () -> service.updateParty(tenant, contract.getId(), alice.getId(), req("Alice", "x@example.com", null)));
    }
}
