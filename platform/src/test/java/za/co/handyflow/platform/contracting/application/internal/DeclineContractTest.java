package za.co.handyflow.platform.contracting.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import za.co.handyflow.platform.contracting.domain.model.*;
import za.co.handyflow.platform.contracting.domain.repository.*;
import za.co.handyflow.platform.notifications.application.Recipient;
import za.co.handyflow.platform.notifications.application.TenantAdminRecipients;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * A signer declines: the contract ends as DECLINED, nobody else can sign, every link and code is cancelled, the tenant's own people are
 * told (never a platform-wide inbox), and the other signers are told it is closed without the decliner's reason.
 */
@ExtendWith(MockitoExtension.class)
class DeclineContractTest {

    @Mock ContractRepository contractRepo;
    @Mock ContractPartyRepository partyRepo;
    @Mock ContractSigningTokenRepository signingTokenRepo;
    @Mock OtpService otpService;
    @Mock EmailService emailService;
    @Mock SigningPolicy signingPolicy;
    @Mock TenantAdminRecipients staffRecipients;
    @InjectMocks ContractingService service;

    TenantId tenant = TenantId.generate();
    Contract contract;
    ContractParty alice, bob;

    @BeforeEach
    void setUp() {
        contract = Contract.create(tenant, "CON-1", "Supply agreement", "SERVICE", "<p>Body</p>", null, UUID.randomUUID());
        contract.send();
        alice = ContractParty.create(tenant, contract.getId(), "INDIVIDUAL", "CLIENT", "Alice", "alice@example.com", "0820000001", null, 1);
        bob = ContractParty.create(tenant, contract.getId(), "INDIVIDUAL", "SUPPLIER", "Bob", "bob@example.com", "0820000002", null, 2);
        lenient().when(contractRepo.findForUpdate(tenant.getValue(), contract.getId())).thenReturn(Optional.of(contract));
        lenient().when(contractRepo.findActiveById(tenant, contract.getId())).thenReturn(Optional.of(contract));
        lenient().when(partyRepo.findByContract(contract.getId())).thenReturn(List.of(alice, bob));
        lenient().when(signingTokenRepo.findAllActiveByPartyId(any())).thenReturn(List.of());
    }

    @Test
    void declineEndsTheContractAndTellsTheTenantsOwnPeople() {
        Recipient creator = Recipient.user(UUID.randomUUID(), "Thandi", "thandi@acme.co.za", null);
        when(staffRecipients.resolveUsers(eq(tenant), any())).thenReturn(List.of(creator));

        service.declineByToken(tenant, contract.getId(), alice.getId(), "Price is wrong");

        assertEquals("DECLINED", contract.getStatus());
        assertEquals("DECLINED", alice.getSigningStatus());
        verify(otpService).invalidate(alice.getId().toString());
        verify(otpService).invalidate(bob.getId().toString());
        verify(emailService).send(eq("thandi@acme.co.za"), contains("declined"), contains("Price is wrong"));
        verify(emailService).send(eq("bob@example.com"), contains("closed"), argThat(body -> !body.contains("Price is wrong")));
        verify(emailService, never()).send(eq("alice@example.com"), anyString(), anyString());
        verify(staffRecipients, never()).resolveTenantAdmins(any(TenantId.class));
    }

    @Test
    void administratorsAreToldWhenTheCreatorCannotBeReached() {
        when(staffRecipients.resolveUsers(eq(tenant), any())).thenReturn(List.of());
        when(staffRecipients.resolveTenantAdmins(tenant)).thenReturn(List.of(Recipient.user(UUID.randomUUID(), "Admin", "admin@acme.co.za", null)));
        service.declineByToken(tenant, contract.getId(), alice.getId(), null);
        verify(emailService).send(eq("admin@acme.co.za"), contains("declined"), anyString());
    }

    @Test
    void nobodyCanSignOrDeclineAgainOnceDeclined() {
        when(staffRecipients.resolveUsers(eq(tenant), any())).thenReturn(List.of());
        service.declineByToken(tenant, contract.getId(), alice.getId(), "No");
        assertThrows(IllegalStateException.class, () -> service.declineByToken(tenant, contract.getId(), bob.getId(), "Me too"));
        assertThrows(IllegalStateException.class, () -> service.signContract(tenant, contract.getId(), bob.getId(),
                new za.co.handyflow.platform.contracting.dto.SignContractRequest("123456", null), "10.0.0.1", "agent", null));
    }
}
