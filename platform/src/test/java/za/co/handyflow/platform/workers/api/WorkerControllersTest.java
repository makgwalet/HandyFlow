package za.co.handyflow.platform.workers.api;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import za.co.handyflow.platform.WebMvcTestSecuritySupport;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.WorkerApp;
import za.co.handyflow.platform.shared.WorkerApps;
import za.co.handyflow.platform.shared.WorkerToken;
import za.co.handyflow.platform.workers.application.Sync;
import za.co.handyflow.platform.workers.application.WorkerSignIn;
import za.co.handyflow.platform.workers.application.Workers;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({WorkerDoorController.class, WorkerSelfController.class, WorkerSyncController.class, WorkerAdminController.class})
@Import(WebMvcTestSecuritySupport.class)
class WorkerControllersTest {

    static final UUID TENANT = UUID.randomUUID(), PHONE = UUID.randomUUID();
    static final String ME = "7b0c1f6e-3f0f-4b7e-9d53-0f3a6f0a1b11", ITEM = "{\"items\":[{\"id\":\"" + ME + "\",\"type\":\"LOAD_START\",\"payload\":{\"loadId\":\"x\"},\"capturedAt\":\"2026-12-27T08:00:00+02:00\",\"offset\":\"+02:00\"}]}";
    static final WorkerToken TOKEN = new WorkerToken("fuel-driver", PHONE, UUID.randomUUID(), false);

    @Autowired MockMvc mvc;
    @MockitoBean Workers workers;
    @MockitoBean WorkerSignIn signIn;
    @MockitoBean Sync sync;
    @MockitoBean WorkerApps apps;
    @MockitoBean FeatureGuard featureGuard;

    @BeforeEach void who() {
        TenantContext.setTenantId(TENANT.toString()); TenantContext.setUserId(ME);
        WorkerApp app = mock(WorkerApp.class);
        when(app.moduleKey()).thenReturn("fuel");
        when(apps.find("fuel-driver")).thenReturn(Optional.of(app));
    }
    @AfterEach void clear() { TenantContext.clear(); }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder body(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder b, String json) { return b.contentType(MediaType.APPLICATION_JSON).content(json); }

    @Test @DisplayName("Registering and signing in are open; everything else needs a sign-in")
    void doors() throws Exception {
        mvc.perform(body(post("/api/v1/devices/activate"), "{\"code\":\"ABCD-2345\",\"publicKey\":\"k\"}")).andExpect(status().isCreated());
        mvc.perform(body(post("/api/v1/auth/worker-sessions"), "{\"deviceId\":\"" + PHONE + "\",\"staffNo\":\"D-1\",\"pin\":\"804716\",\"signedAt\":5,\"signature\":\"s\"}")).andExpect(status().isCreated());
        verify(signIn).signIn(new WorkerSignIn.Proof(PHONE, 5, "s"), "D-1", "804716");
        mvc.perform(body(post("/api/v1/auth/worker-sessions"), "{\"staffNo\":\"D-1\"}")).andExpect(status().isBadRequest());
        when(signIn.renew(any(), any())).thenThrow(new HandyFlowException("This phone was blocked.", HttpStatus.UNAUTHORIZED, "DEVICE_REVOKED"));
        mvc.perform(body(post("/api/v1/auth/worker-sessions/renew"), "{\"deviceId\":\"" + PHONE + "\",\"refreshToken\":\"t\",\"signedAt\":5,\"signature\":\"s\"}")).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.errorCode").value("DEVICE_REVOKED"));
        mvc.perform(get("/api/v1/workers")).andExpect(status().is4xxClientError());
        mvc.perform(body(post("/api/v1/sync/fuel-driver/batches"), ITEM)).andExpect(status().is4xxClientError());
        mvc.perform(delete("/api/v1/devices/{id}", PHONE)).andExpect(status().is4xxClientError());
    }

    @Test @WithMockUser(username = ME, authorities = {"FUEL_DRIVER", "WORKER_MANAGE"}) @DisplayName("Rights of the web are not enough to send, whatever they are")
    void webCannotSend() throws Exception {
        mvc.perform(body(post("/api/v1/sync/fuel-driver/batches"), ITEM).requestAttr(WorkerToken.ATTRIBUTE, TOKEN)).andExpect(status().isForbidden());
        mvc.perform(body(post("/api/v1/worker/pin"), "{\"pin\":\"1\",\"newPin\":\"2\"}").requestAttr(WorkerToken.ATTRIBUTE, TOKEN)).andExpect(status().isForbidden());
        verify(sync, never()).batch(any(), any(), any(), any());
    }

    @Test @WithMockUser(username = ME, authorities = "WORKER_SEND") @DisplayName("Sending: the person and the company come from the token, the app has to be its own, and the plan is asked")
    void sending() throws Exception {
        when(sync.batch(any(), any(), any(), any())).thenReturn(List.of(new Sync.Result(UUID.fromString(ME), Sync.State.CONFLICT, "MOVED_ON", "Given to somebody else", false, false)));
        mvc.perform(body(post("/api/v1/sync/fuel-driver/batches"), ITEM).requestAttr(WorkerToken.ATTRIBUTE, TOKEN)).andExpect(status().isOk()).andExpect(jsonPath("$.data.results[0].state").value("CONFLICT")).andExpect(jsonPath("$.data.results[0].id").value(ME));
        verify(sync).batch(eq(TenantId.of(TENANT)), eq(UUID.fromString(ME)), eq(TOKEN), any());
        verify(featureGuard).requireModule("fuel");
        mvc.perform(body(post("/api/v1/sync/other/batches"), ITEM).requestAttr(WorkerToken.ATTRIBUTE, TOKEN)).andExpect(status().isForbidden());
        mvc.perform(body(post("/api/v1/sync/fuel-driver/batches"), "{\"items\":[]}").requestAttr(WorkerToken.ATTRIBUTE, TOKEN)).andExpect(status().isBadRequest());
        mvc.perform(body(post("/api/v1/worker/sign-out"), "").requestAttr(WorkerToken.ATTRIBUTE, TOKEN)).andExpect(status().isForbidden());   // only sending
        mvc.perform(multipart("/api/v1/sync/fuel-driver/files").file(new MockMultipartFile("file", "a.jpg", "image/jpeg", new byte[]{1})).param("id", ME).param("type", "LOAD_PHOTO").param("payload", "{}").param("capturedAt", "2026-12-27T08:00:00Z")
                .requestAttr(WorkerToken.ATTRIBUTE, TOKEN)).andExpect(status().isOk());
        doThrow(new HandyFlowException("Read only", HttpStatus.PAYMENT_REQUIRED, "SUBSCRIPTION_READ_ONLY")).when(featureGuard).requireModule("fuel");
        mvc.perform(body(post("/api/v1/sync/fuel-driver/batches"), ITEM).requestAttr(WorkerToken.ATTRIBUTE, TOKEN)).andExpect(status().isPaymentRequired());
    }

    @Test @WithMockUser(username = ME, authorities = "USER_READ") @DisplayName("Looking at people does not open workers, phones or their work")
    void otherRight() throws Exception {
        for (String p : new String[]{"/api/v1/workers", "/api/v1/workers/options", "/api/v1/workers/reviews", "/api/v1/workers/settings", "/api/v1/devices"}) mvc.perform(get(p)).andExpect(status().isForbidden());
    }

    @Test @WithMockUser(username = ME, authorities = "DEVICE_MANAGE") @DisplayName("Whoever looks after phones blocks one with a reason, and does not add workers")
    void phones() throws Exception {
        mvc.perform(body(delete("/api/v1/devices/{id}", PHONE), "{}")).andExpect(status().isBadRequest());
        mvc.perform(body(delete("/api/v1/devices/{id}", PHONE), "{\"reason\":\"Lost\"}")).andExpect(status().isOk());
        verify(workers).revoke(TenantId.of(TENANT), UUID.fromString(ME), PHONE, "Lost");
        doThrow(new HandyFlowException("Phone not found", HttpStatus.NOT_FOUND, "NOT_FOUND")).when(workers).revoke(any(), any(), any(), any());
        mvc.perform(body(delete("/api/v1/devices/{id}", UUID.randomUUID()), "{\"reason\":\"Lost\"}")).andExpect(status().isNotFound());
        mvc.perform(body(post("/api/v1/workers"), "{\"employeeId\":\"" + ME + "\",\"app\":\"fuel-driver\"}")).andExpect(status().isForbidden());
        mvc.perform(body(post("/api/v1/workers/{id}/pin-reset", PHONE), "")).andExpect(status().isForbidden());
        mvc.perform(body(put("/api/v1/workers/settings"), "{\"offlineHours\":24}")).andExpect(status().isOk());
    }

    @Test @WithMockUser(username = ME, authorities = "WORKER_MANAGE") @DisplayName("A PIN is shown once and never kept by a browser on the way")
    void secrets() throws Exception {
        when(workers.resetPin(any(), any(), any())).thenReturn("804716");
        mvc.perform(body(post("/api/v1/workers/{id}/pin-reset", PHONE), "")).andExpect(status().isOk()).andExpect(jsonPath("$.data.pin").value("804716")).andExpect(header().string("Cache-Control", "no-store"));
        mvc.perform(body(post("/api/v1/workers"), "{\"app\":\"fuel-driver\"}")).andExpect(status().isBadRequest());
        mvc.perform(body(post("/api/v1/workers"), "{\"employeeId\":\"" + ME + "\",\"app\":\"fuel-driver\"}")).andExpect(status().isCreated());
        mvc.perform(body(delete("/api/v1/devices/{id}", PHONE), "{\"reason\":\"Lost\"}")).andExpect(status().isForbidden());
    }
}
