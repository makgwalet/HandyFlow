package za.co.handyflow.platform.identity.api;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import za.co.handyflow.platform.WebMvcTestSecuritySupport;
import za.co.handyflow.platform.identity.application.internal.PortalAccountService;
import za.co.handyflow.platform.shared.PortalDoor;
import za.co.handyflow.platform.shared.RateLimiter;


import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(PortalAccountController.class)
@Import(WebMvcTestSecuritySupport.class)
class PortalAccountControllerTest {

    static final String ME = "6f3b2f0e-5b0f-4c57-9f5e-0f3a3f3b2f0e";

    @Autowired MockMvc mvc;
    @Autowired RateLimiter rateLimiter;   // a mock from WebMvcTestSecuritySupport
    @MockitoBean PortalAccountService service;

    @BeforeEach
    void allow() { when(rateLimiter.tryConsume(anyString(), anyInt(), anyLong())).thenReturn(true); }

    private ResultActions send(String path, String body) throws Exception {
        return mvc.perform(post("/api/v1/portal/account" + path).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    @DisplayName("Asking for a link and using it need no sign-in; an unknown portal is not found")
    void open() throws Exception {
        send("/legal/forgot-password", "{\"email\":\"a@b.co\"}").andExpect(status().isOk());
        verify(service).forgotPassword(PortalDoor.LEGAL, "a@b.co");
        send("/legal/reset-password", "{\"token\":\"t\",\"newPassword\":\"long-enough\"}").andExpect(status().isOk());
        verify(service).resetPassword(PortalDoor.LEGAL, "t", "long-enough");
        send("/nowhere/forgot-password", "{\"email\":\"a@b.co\"}").andExpect(status().isNotFound());
        send("/legal/forgot-password", "{}").andExpect(status().is4xxClientError());
    }

    @Test
    @DisplayName("Changing a password needs a portal sign-in")
    void changeSignedOut() throws Exception {
        send("/legal/change-password", "{\"currentPassword\":\"a\",\"newPassword\":\"long-enough\"}").andExpect(status().is4xxClientError());
        verifyNoInteractions(service);
    }

    @Test
    @WithMockUser(username = ME, authorities = "HR_MANAGE")
    @DisplayName("A staff sign-in is not a portal sign-in")
    void changeAsStaff() throws Exception {
        send("/legal/change-password", "{\"currentPassword\":\"a\",\"newPassword\":\"long-enough\"}").andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }
}
