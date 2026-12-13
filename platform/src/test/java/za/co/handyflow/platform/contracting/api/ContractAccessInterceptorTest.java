package za.co.handyflow.platform.contracting.api;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import za.co.handyflow.platform.contracting.application.internal.ContractApprovalService;
import za.co.handyflow.platform.contracting.application.internal.ContractConfidentiality;
import za.co.handyflow.platform.contracting.application.internal.ContractFeatures;
import za.co.handyflow.platform.contracting.domain.model.ContractFeatureRules.Feature;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ContractAccessInterceptorTest {

    private final UUID tenant = UUID.randomUUID(), user = UUID.randomUUID(), contract = UUID.randomUUID();
    private ContractConfidentiality confidentiality;
    private ContractFeatures features;
    private ContractApprovalService approvals;
    private ContractAccessInterceptor interceptor;

    @BeforeEach
    void setUp() {
        confidentiality = mock(ContractConfidentiality.class);
        features = mock(ContractFeatures.class);
        approvals = mock(ContractApprovalService.class);
        lenient().when(features.enabled(any(), any())).thenReturn(true);
        interceptor = new ContractAccessInterceptor(confidentiality, features, approvals);
        TenantContext.setTenantId(tenant.toString());
        TenantContext.setUserId(user.toString());
    }

    @AfterEach
    void tearDown() { TenantContext.clear(); }

    private void call(String path) {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", path);
        interceptor.preHandle(req, new MockHttpServletResponse(), new Object());
    }

    @Test
    void aContractTheUserMayNotOpenAnswersNotFound() {
        when(confidentiality.canOpen(any(), eq(contract), eq(user), anyBoolean())).thenReturn(false);
        HandyFlowException e = assertThrows(HandyFlowException.class, () -> call("/api/v1/contracts/" + contract + "/pdf"));
        assertEquals("NOT_FOUND", e.getErrorCode());
    }

    @Test
    void anOpenContractPasses() {
        when(confidentiality.canOpen(any(), eq(contract), eq(user), anyBoolean())).thenReturn(true);
        call("/api/v1/contracts/" + contract);
        call("/api/v1/contracts/templates");
        verify(confidentiality, times(1)).canOpen(any(), any(), any(), anyBoolean());
    }

    @Test
    void anObligationIsCheckedAgainstItsContract() {
        UUID obligation = UUID.randomUUID();
        when(confidentiality.contractOfObligation(any(), eq(obligation))).thenReturn(Optional.of(contract));
        when(confidentiality.canOpen(any(), eq(contract), eq(user), anyBoolean())).thenReturn(false);
        assertThrows(HandyFlowException.class, () -> call("/api/v1/contracts/obligations/" + obligation + "/complete"));
    }

    @Test
    void anApprovalIsCheckedAgainstItsContract() {
        UUID approval = UUID.randomUUID();
        when(approvals.contractIdForApproval(any(), eq(approval))).thenReturn(Optional.of(contract));
        when(confidentiality.canOpen(any(), eq(contract), eq(user), anyBoolean())).thenReturn(false);
        assertThrows(HandyFlowException.class, () -> call("/api/v1/contracts/approvals/" + approval + "/approve"));
    }

    @Test
    void anApprovalWithNoContractPasses() {
        UUID approval = UUID.randomUUID();
        when(approvals.contractIdForApproval(any(), eq(approval))).thenReturn(Optional.empty());
        call("/api/v1/contracts/approvals/" + approval);
        verify(confidentiality, never()).canOpen(any(), any(), any(), anyBoolean());
    }

    @Test
    void aSwitchedOffFeatureAnswersForbidden() {
        when(features.enabled(any(), eq(Feature.NEGOTIATION))).thenReturn(false);
        HandyFlowException e = assertThrows(HandyFlowException.class, () -> call("/api/v1/contracts/" + contract + "/negotiation/sessions"));
        assertEquals("FEATURE_NOT_INCLUDED", e.getErrorCode());
    }

    @Test
    void aRequestWithNoSignedInPersonIsLeftToTheSecurityChain() {
        TenantContext.clear();
        call("/api/v1/contracts/" + contract);
        verifyNoInteractions(confidentiality);
    }
}
