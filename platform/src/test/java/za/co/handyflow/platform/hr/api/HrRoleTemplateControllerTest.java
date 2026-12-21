package za.co.handyflow.platform.hr.api;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import za.co.handyflow.platform.WebMvcTestSecuritySupport;
import za.co.handyflow.platform.hr.application.internal.HrRoleTemplateService;
import za.co.handyflow.platform.hr.dto.HrRoleTemplateResponse;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(HrRoleTemplateController.class)
@Import(WebMvcTestSecuritySupport.class)
class HrRoleTemplateControllerTest {

    @Autowired MockMvc mvc;
    @MockitoBean HrRoleTemplateService service;

    static final String BASE = "/api/v1/hr/role-templates";

    @Test
    @WithMockUser(authorities = "HR_READ")
    @DisplayName("Without HR_MANAGE or ROLE_MANAGE the templates are not listed")
    void listingIsRefused() throws Exception {
        mvc.perform(get(BASE)).andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test
    @WithMockUser(authorities = "HR_MANAGE")
    @DisplayName("HR managers may see the role templates, but only a role admin may add one")
    void addingNeedsRoleManage() throws Exception {
        when(service.list(any())).thenReturn(new HrRoleTemplateResponse(List.of(), List.of()));
        mvc.perform(get(BASE)).andExpect(status().isOk());
        mvc.perform(post(BASE + "/hr.officer/add").with(csrf())).andExpect(status().isForbidden());
        verify(service, never()).add(any(), any());
    }

    @Test
    @WithMockUser(authorities = "ROLE_MANAGE")
    @DisplayName("A role admin adds a role template")
    void roleAdminAdds() throws Exception {
        when(service.add(any(), eq("hr.officer"))).thenReturn(new HrRoleTemplateResponse.Added(UUID.randomUUID(), "HR officer", List.of("HR_READ"), List.of()));
        mvc.perform(post(BASE + "/hr.officer/add").with(csrf())).andExpect(status().isCreated());
    }
}
