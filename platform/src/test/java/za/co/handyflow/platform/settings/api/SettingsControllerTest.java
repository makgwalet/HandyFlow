package za.co.handyflow.platform.settings.api;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import za.co.handyflow.platform.WebMvcTestSecuritySupport;
import za.co.handyflow.platform.settings.application.SettingsService;
import za.co.handyflow.platform.settings.application.SettingsService.Change;
import za.co.handyflow.platform.settings.application.SettingsService.Definitions;
import za.co.handyflow.platform.settings.application.SettingsService.From;
import za.co.handyflow.platform.settings.application.SettingsService.Problem;
import za.co.handyflow.platform.settings.application.SettingsService.Refused;
import za.co.handyflow.platform.settings.application.SettingsService.Save;
import za.co.handyflow.platform.settings.application.SettingsService.Value;
import za.co.handyflow.platform.settings.application.SettingsService.Values;
import za.co.handyflow.platform.settings.application.SettingsService.Who;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(SettingsController.class)
@Import(WebMvcTestSecuritySupport.class)
class SettingsControllerTest {

    static final UUID TENANT = UUID.randomUUID();
    static final String ME = "7b0c1f6e-3f0f-4b7e-9d53-0f3a6f0a1b11", BASE = "/api/v1/settings";
    static final Who WHO = new Who(TenantId.of(TENANT), UUID.fromString(ME), Set.of("SETTINGS_MANAGE", "USER_READ"));
    static final Value NOW = new Value("a.b", "8", new From("COMPANY", null), true, "1", new From("STANDARD", null), "2.ab", true, List.of());

    @Autowired MockMvc mvc;
    @MockitoBean SettingsService settings;

    @BeforeEach void who() { TenantContext.setTenantId(TENANT.toString()); TenantContext.setUserId(ME); }
    @AfterEach void clear() { TenantContext.clear(); }

    @Test @DisplayName("Not signed in: nothing")
    void anonymous() throws Exception {
        for (String p : new String[]{"/definitions", "/values", "/history/a.b"}) mvc.perform(get(BASE + p)).andExpect(status().is4xxClientError());
        mvc.perform(put(BASE + "/values").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().is4xxClientError());
        mvc.perform(delete(BASE + "/booked/{id}", ME)).andExpect(status().is4xxClientError());
        verifyNoInteractions(settings);
    }

    @Test @WithMockUser(username = ME, authorities = {"SETTINGS_MANAGE", "USER_READ"}) @DisplayName("The company, the person and the rights come from the token, and no answer is kept by the browser")
    void reads() throws Exception {
        when(settings.definitions(WHO)).thenReturn(new Definitions(List.of(), List.of(), List.of()));
        when(settings.values(WHO, "UNIT:x")).thenReturn(new Values("UNIT:x", "Durban", List.of(NOW)));
        mvc.perform(get(BASE + "/definitions").param("tenantId", UUID.randomUUID().toString())).andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"));
        mvc.perform(get(BASE + "/values").param("scope", "UNIT:x")).andExpect(status().isOk()).andExpect(jsonPath("$.data.name").value("Durban")).andExpect(jsonPath("$.data.values[0].version").value("2.ab"));
        verify(settings).definitions(WHO);
    }

    @Test @WithMockUser(username = ME, authorities = {"SETTINGS_MANAGE", "USER_READ"}) @DisplayName("Saving: 409 has the values as they are now, 422 the problem of each field, 404 what is not there for this person")
    void saves() throws Exception {
        when(settings.values(any(), any())).thenReturn(new Values("COMPANY", null, List.of(NOW)));
        String body = "{\"changes\":[{\"key\":\"a.b\",\"value\":\"7\",\"version\":\"1.aa\"},{\"key\":\"a.c\",\"reset\":true,\"version\":\"0\"},{\"key\":\"a.d\",\"restore\":3,\"version\":\"4.c\"}],\"reason\":\"why\",\"startsOn\":\"2027-02-01\"}";
        var request = put(BASE + "/values").contentType(MediaType.APPLICATION_JSON).content(body);
        mvc.perform(request).andExpect(status().isOk()).andExpect(jsonPath("$.data.values[0].value").value("8"));
        verify(settings).save(eq(WHO), eq(null), eq(new Save(List.of(new Change("a.b", "7", null, null, "1.aa"), new Change("a.c", null, true, null, "0"), new Change("a.d", null, null, 3, "4.c")), "why", LocalDate.of(2027, 2, 1))));
        doThrow(new Refused(HttpStatus.CONFLICT, "VERSION_CONFLICT", "Somebody else changed it", List.of(NOW))).when(settings).save(any(), any(), any());
        mvc.perform(request).andExpect(status().isConflict()).andExpect(jsonPath("$.errorCode").value("VERSION_CONFLICT")).andExpect(jsonPath("$.data[0].value").value("8"));
        doThrow(new Refused(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", "Choose one", List.of(new Problem("a.b", "INVALID", "Choose one")))).when(settings).save(any(), any(), any());
        mvc.perform(request).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.data[0].field").value("a.b"));
        doThrow(new HandyFlowException("Not found", HttpStatus.NOT_FOUND, "NOT_FOUND")).when(settings).save(any(), any(), any());
        mvc.perform(request).andExpect(status().isNotFound());
    }
}
