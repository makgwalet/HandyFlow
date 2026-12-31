package za.co.handyflow.platform.security.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * @param phoneOrEmployeeCode whose phone is replaced, as on the sign-in screen. Without it the request is refused, unless old app versions are still let in
 *                            (app.security.guard-activation.old-app-until)
 */
public record ActivateDeviceReplacementRequest(
        @NotBlank @Pattern(regexp = "\\d{6}", message = "Code must be exactly 6 digits") String code,
        @NotBlank @Size(max = 200) String newDeviceHardwareId,
        @Size(max = 150) String newDeviceName,
        @Size(max = 60) String phoneOrEmployeeCode
) {}
