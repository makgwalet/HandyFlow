package za.co.handyflow.platform.billing.api;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import za.co.handyflow.platform.WebMvcTestSecuritySupport;
import za.co.handyflow.platform.billing.application.internal.ModuleService;
import za.co.handyflow.platform.billing.dto.ModuleCatalogueResponse;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(ModuleController.class)
@Import(WebMvcTestSecuritySupport.class)
class ModuleControllerTest {

    static final String BASE = "/api/v1/billing/modules";
    @Autowired MockMvc mvc;
    @MockitoBean ModuleService modules;

    @Test @DisplayName("The price list is readable without signing in, with the trial length; nothing else under it is")
    void onlyThePriceListIsPublic() throws Exception {
        when(modules.getCatalogue()).thenReturn(List.of(new ModuleCatalogueResponse(UUID.randomUUID(), "fleet", "Fleet", "", new BigDecimal("299"), "ZAR", "Car", "INDUSTRY", 1, 30, "Fleet", "Vehicles & trips", "SKY", "SOLD", "BUSINESS", true)));
        mvc.perform(get(BASE)).andExpect(status().isOk()).andExpect(jsonPath("$.data[0].monthlyPrice").value(299)).andExpect(jsonPath("$.data[0].trialDays").value(30))
                .andExpect(jsonPath("$.data[0].icon").value("Car")).andExpect(jsonPath("$.data[0].shortName").value("Fleet"));
        mvc.perform(get(BASE + "/mine")).andExpect(status().is4xxClientError());
        mvc.perform(get(BASE + "/fleet/activation-preview")).andExpect(status().is4xxClientError());
        mvc.perform(post(BASE + "/activate-batch").contentType(MediaType.APPLICATION_JSON).content("{\"moduleKeys\":[\"fleet\"]}")).andExpect(status().is4xxClientError());
    }

    @Test @WithMockUser(authorities = "BILLING_MANAGE")
    @DisplayName("A discount code reaches the service (H4)")
    void theDiscountCodeIsPassedOn() throws Exception {
        mvc.perform(post(BASE + "/activate").contentType(MediaType.APPLICATION_JSON).content("{\"moduleKey\":\"fleet\",\"discountCode\":\"WELCOME\"}")).andExpect(status().isOk());
        verify(modules).activateModule(any(TenantId.class), eq("fleet"), eq("WELCOME"), any());
    }

    @Test @WithMockUser(authorities = "BILLING_MANAGE")
    @DisplayName("A trial length sent with a batch is accepted and ignored (H3)")
    void trialDaysAreIgnored() throws Exception {
        mvc.perform(post(BASE + "/activate-batch").contentType(MediaType.APPLICATION_JSON).content("{\"moduleKeys\":[\"fleet\"],\"trialDays\":3650}")).andExpect(status().isOk());
        verify(modules).activateModules(any(TenantId.class), eq(List.of("fleet")), any());   // there is no way left to pass a length
    }
}
