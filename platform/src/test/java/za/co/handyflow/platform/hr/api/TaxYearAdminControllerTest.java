package za.co.handyflow.platform.hr.api;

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
import za.co.handyflow.platform.hr.application.internal.TaxYearAdminService;

import java.util.List;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(TaxYearAdminController.class)
@Import(WebMvcTestSecuritySupport.class)
class TaxYearAdminControllerTest {

    @Autowired MockMvc mvc;
    @MockitoBean TaxYearAdminService service;

    static final String BASE = "/api/v1/admin/hr/tax-years";

    @Test
    @WithMockUser(authorities = {"HR_MANAGE", "PAYROLL_CONFIGURATION_ADMIN"})
    @DisplayName("A company user, even a payroll admin, cannot read or change the national tax years")
    void companyUsersAreRefused() throws Exception {
        mvc.perform(get(BASE)).andExpect(status().isForbidden());
        mvc.perform(put(BASE).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isForbidden());
        mvc.perform(post(BASE + "/2028/approve").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"ok\"}")).andExpect(status().isForbidden());
        mvc.perform(delete(BASE + "/2028").with(csrf())).andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test
    @WithMockUser(roles = "SUPERADMIN")
    @DisplayName("A platform administrator can list the tax years")
    void platformAdminLists() throws Exception {
        when(service.list()).thenReturn(List.of());
        mvc.perform(get(BASE)).andExpect(status().isOk());
    }
}
