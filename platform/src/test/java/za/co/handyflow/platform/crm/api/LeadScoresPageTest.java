package za.co.handyflow.platform.crm.api;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import za.co.handyflow.platform.WebMvcTestSecuritySupport;
import za.co.handyflow.platform.crm.application.internal.LeadScoringService;
import za.co.handyflow.platform.crm.dto.LeadScoreResponse;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ListPage;
import za.co.handyflow.platform.shared.ListRequest;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** How one page of a list looks from outside. The other lists use the same parameters and the same answer. */
@WebMvcTest(LeadScoringController.class)
@Import(WebMvcTestSecuritySupport.class)
class LeadScoresPageTest {

    static final UUID TENANT = UUID.randomUUID();
    static final String BASE = "/api/v1/crm/scoring/scores/page";

    @Autowired MockMvc mvc;
    @MockitoBean LeadScoringService service;

    @BeforeEach void who() { TenantContext.setTenantId(TENANT.toString()); }
    @AfterEach void clear() { TenantContext.clear(); }

    @Test @WithMockUser(authorities = "INVOICE_READ") @DisplayName("Without the right of the old list it is closed")
    void otherRight() throws Exception { mvc.perform(get(BASE)).andExpect(status().isForbidden()); }

    @Test @WithMockUser(authorities = "CUSTOMER_READ") @DisplayName("q, sort, size, cursor and total reach the list; the answer has items, nextCursor and total")
    void parameters() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.scoresPage(any(), any())).thenReturn(new ListPage<>(List.of(new LeadScoreResponse(id, 40, null, List.of())), "abc", 7L));
        mvc.perform(get(BASE).param("q", "nkosi").param("sort", "-name").param("size", "20").param("cursor", "xyz").param("total", "true"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.items.length()").value(1)).andExpect(jsonPath("$.data.nextCursor").value("abc")).andExpect(jsonPath("$.data.total").value(7));
        verify(service).scoresPage(TenantId.of(TENANT), new ListRequest("nkosi", "-name", 20, "xyz", true));
    }

    @Test @WithMockUser(authorities = "CUSTOMER_READ") @DisplayName("Nothing asked is the first page in the usual order")
    void nothing() throws Exception {
        when(service.scoresPage(any(), any())).thenReturn(new ListPage<>(List.of(), null, null));
        mvc.perform(get(BASE)).andExpect(status().isOk());
        verify(service).scoresPage(TenantId.of(TENANT), ListRequest.FIRST);
    }

    @Test @WithMockUser(authorities = "CUSTOMER_READ") @DisplayName("A wrong cursor or order is 422 VALIDATION_FAILED")
    void refused() throws Exception {
        when(service.scoresPage(any(), any())).thenThrow(new HandyFlowException("This list can be sorted by createdAt, name", HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED"));
        mvc.perform(get(BASE).param("sort", "x")).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"));
    }
}
