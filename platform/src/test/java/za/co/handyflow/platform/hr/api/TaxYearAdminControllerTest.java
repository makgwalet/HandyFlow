package za.co.handyflow.platform.hr.api;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import za.co.handyflow.platform.WebMvcTestSecuritySupport;
import za.co.handyflow.platform.admin.application.internal.AdminTokenService;
import za.co.handyflow.platform.hr.application.internal.TaxYearAdminService;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(TaxYearAdminController.class)
@Import(WebMvcTestSecuritySupport.class)
class TaxYearAdminControllerTest {

    @Autowired MockMvc mvc;
    @Autowired AdminTokenService tokens;
    @MockitoBean TaxYearAdminService service;

    static final String BASE = "/api/v1/admin/hr/tax-years";

    @BeforeEach void sessions() {
        when(tokens.read(anyString())).thenReturn(Optional.empty());
        for (String role : List.of("SUPERADMIN", "SUPPORT")) {
            when(tokens.read(role)).thenReturn(Optional.of(new AdminTokenService.Session(UUID.randomUUID(), AdminTokenService.State.AUTHENTICATED, role, "a@b.c", "A")));
        }
    }

    private static MockHttpServletRequestBuilder as(String token, MockHttpServletRequestBuilder r) {
        return r.header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON);
    }

    private void changesAre(String token, int expected) throws Exception {
        mvc.perform(as(token, put(BASE)).content("{}")).andExpect(status().is(expected));
        mvc.perform(as(token, post(BASE + "/2028/approve")).content("{\"note\":\"ok\"}")).andExpect(status().is(expected));
        mvc.perform(as(token, delete(BASE + "/2028"))).andExpect(status().is(expected));
    }

    @Test
    @DisplayName("A company user's token cannot read or change the national tax years, whatever it holds")
    void companyUsersAreRefused() throws Exception {
        mvc.perform(as("company-token", get(BASE))).andExpect(status().isUnauthorized());
        changesAre("company-token", 401);
        verifyNoInteractions(service);
    }

    @Test
    @DisplayName("Support staff cannot change them")
    void supportCannotChange() throws Exception {
        changesAre("SUPPORT", 403);
        verifyNoInteractions(service);
    }

    @Test
    @DisplayName("A platform administrator can list the tax years")
    void platformAdminLists() throws Exception {
        when(service.list()).thenReturn(List.of());
        mvc.perform(as("SUPERADMIN", get(BASE))).andExpect(status().isOk());
    }
}
