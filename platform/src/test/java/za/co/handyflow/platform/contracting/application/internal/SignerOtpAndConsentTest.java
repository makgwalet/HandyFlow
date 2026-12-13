package za.co.handyflow.platform.contracting.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import za.co.handyflow.platform.contracting.domain.model.*;
import za.co.handyflow.platform.contracting.domain.repository.*;
import za.co.handyflow.platform.contracting.dto.SignContractRequest;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** A signer with no phone gets the code by email; one with neither is refused; the public signing call needs the consent tick. */
@ExtendWith(MockitoExtension.class)
class SignerOtpAndConsentTest {

    @Mock ContractRepository contractRepo;
    @Mock ContractPartyRepository partyRepo;
    @Mock OtpService otpService;
    @Mock EmailService emailService;
    @Mock SigningPolicy signingPolicy;
    @Mock OtpRateLimitRepository otpRateLimitRepo;
    @InjectMocks ContractingService service;

    TenantId tenant = TenantId.generate();
    Contract contract;

    @BeforeEach
    void setUp() {
        contract = Contract.create(tenant, "CON-1", "Supply <agreement>", "SERVICE", "<p>Body</p>", null, UUID.randomUUID());
        contract.send();
        lenient().when(contractRepo.findActiveById(tenant, contract.getId())).thenReturn(Optional.of(contract));
    }

    private ContractParty party(String phone, String email) {
        ContractParty p = ContractParty.create(tenant, contract.getId(), "INDIVIDUAL", "CLIENT", "Alice", email, phone, null, 1);
        lenient().when(partyRepo.findByContract(contract.getId())).thenReturn(List.of(p));
        return p;
    }

    @Test
    void noPhoneMeansTheCodeGoesByEmail() {
        ContractParty alice = party(null, "alice@example.com");
        when(otpService.generateAndStore(alice.getId().toString())).thenReturn("123456");
        String channel = service.requestOtpByToken(tenant, contract.getId(), alice.getId());
        assertEquals("EMAIL", channel);
        verify(emailService).send(eq("alice@example.com"), contains("signing code"), contains("123456"));
    }

    @Test
    void noPhoneAndNoEmailIsRefusedAndNothingIsStored() {
        ContractParty alice = party(null, null);
        assertThrows(IllegalStateException.class, () -> service.requestOtpByToken(tenant, contract.getId(), alice.getId()));
        verifyNoInteractions(otpService);
    }

    @Test
    void theEmailedCodeEscapesTheContractTitle() {
        ContractParty alice = party(null, "alice@example.com");
        when(otpService.generateAndStore(alice.getId().toString())).thenReturn("654321");
        service.requestOtpByToken(tenant, contract.getId(), alice.getId());
        verify(emailService).send(anyString(), anyString(), argThat(body -> body.contains("&lt;agreement&gt;") && !body.contains("<agreement>")));
    }

    @Test
    void publicSigningNeedsTheConsentTick() {
        ContractParty alice = party("0820000001", "alice@example.com");
        assertThrows(IllegalArgumentException.class, () -> service.signByToken(tenant, contract.getId(), alice.getId(),
                new SignContractRequest("123456", null, false), "10.0.0.1", "agent", "tok"));
        assertThrows(IllegalArgumentException.class, () -> service.signByToken(tenant, contract.getId(), alice.getId(),
                new SignContractRequest("123456", null, null), "10.0.0.1", "agent", "tok"));
        verifyNoInteractions(otpService);
    }
}
