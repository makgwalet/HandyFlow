package za.co.handyflow.platform.security.api;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import za.co.handyflow.platform.security.application.internal.GuardAuthService;
import za.co.handyflow.platform.security.application.internal.GuardBulkAccessService;
import za.co.handyflow.platform.shared.GlobalExceptionHandler;
import za.co.handyflow.platform.shared.HandyFlowException;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** What the guard's app sends, and what it is told. */
class GuardActivationControllerTest {

    private final GuardAuthService auth = mock(GuardAuthService.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new GuardAuthController(mock(GuardBulkAccessService.class), auth)).setControllerAdvice(new GlobalExceptionHandler()).build();

    private org.springframework.test.web.servlet.ResultActions send(String body) throws Exception { return mvc.perform(post("/api/v1/auth/guard/activate-device").contentType(MediaType.APPLICATION_JSON).content(body)); }

    @Test @DisplayName("The code, the guard and the phone go to the service")
    void passedOn() throws Exception {
        send("{\"code\":\"123456\",\"phoneOrEmployeeCode\":\"0821234567\",\"newDeviceHardwareId\":\"hw-1\",\"newDeviceName\":\"Samsung\"}").andExpect(status().isOk());
        verify(auth).activateDeviceReplacement("123456", "0821234567", "hw-1", "Samsung");
    }

    @Test @DisplayName("A refusal is a 400 with a reason that names no value")
    void refused() throws Exception {
        when(auth.activateDeviceReplacement(any(), any(), any(), any())).thenThrow(new HandyFlowException("That did not work.", HttpStatus.BAD_REQUEST, "ACTIVATION_REFUSED"));
        send("{\"code\":\"123456\",\"phoneOrEmployeeCode\":\"x\",\"newDeviceHardwareId\":\"hw-1\"}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.errorCode").value("ACTIVATION_REFUSED"));
    }

    @Test @DisplayName("A code that is not six digits does not reach the service")
    void malformed() throws Exception {
        send("{\"code\":\"12\",\"phoneOrEmployeeCode\":\"x\",\"newDeviceHardwareId\":\"hw-1\"}").andExpect(status().isBadRequest());
        verifyNoInteractions(auth);
    }
}
