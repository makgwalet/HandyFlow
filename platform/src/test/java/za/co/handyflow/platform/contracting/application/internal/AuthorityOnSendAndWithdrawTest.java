package za.co.handyflow.platform.contracting.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import za.co.handyflow.platform.contracting.domain.model.*;
import za.co.handyflow.platform.contracting.domain.repository.*;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** When delegated authority is enforced, sending for signing and withdrawing need approval authority too, and nothing changes without it. */
@ExtendWith(MockitoExtension.class)
class AuthorityOnSendAndWithdrawTest {

    @Mock ContractRepository contractRepo;
    @Mock ContractPartyRepository partyRepo;
    @Mock ContractAuthorityService authority;
    @Mock ContractApprovalService approvals;
    @Mock SigningPolicy signingPolicy;
    @InjectMocks ContractingService service;

    TenantId tenant = TenantId.generate();
    Contract contract;

    @BeforeEach
    void setUp() {
        contract = Contract.create(tenant, "CON-1", "Supply agreement", "SERVICE", "<p>Body</p>", null, UUID.randomUUID());
        contract.send();
        lenient().when(contractRepo.findForUpdate(tenant.getValue(), contract.getId())).thenReturn(Optional.of(contract));
        doThrow(new IllegalStateException("You have no delegated contract authority.")).when(authority).assertCurrentUser(tenant, AuthorityAction.APPROVE, contract);
    }

    @Test
    void withdrawWithoutAuthorityChangesNothing() {
        assertThrows(IllegalStateException.class, () -> service.withdraw(tenant, contract.getId(), "Wrong schedule attached to it"));
        assertEquals("SENT", contract.getStatus());
        verify(contractRepo, never()).save(any());
    }

    @Test
    void sendingWithoutAuthorityChangesNothing() {
        Contract draft = Contract.create(tenant, "CON-2", "Other", "SERVICE", "<p>Body</p>", null, UUID.randomUUID());
        lenient().when(contractRepo.findForUpdate(tenant.getValue(), draft.getId())).thenReturn(Optional.of(draft));
        doThrow(new IllegalStateException("You have no delegated contract authority.")).when(authority).assertCurrentUser(tenant, AuthorityAction.APPROVE, draft);
        assertThrows(IllegalStateException.class, () -> service.sendForSigning(tenant, draft.getId()));
        assertEquals("DRAFT", draft.getStatus());
    }
}
