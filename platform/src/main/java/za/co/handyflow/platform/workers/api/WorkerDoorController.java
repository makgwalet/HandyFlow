package za.co.handyflow.platform.workers.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.workers.application.WorkerSignIn;

import java.util.UUID;

/** For the phones of field workers, before anybody is signed in. The code of a supervisor or the key of the phone is what lets them in. */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@Tag(name = "Field workers: signing in", description = "Registering a phone and PIN sign-in")
public class WorkerDoorController {

    public record ActivateBody(@NotBlank(message = "Enter the code") @Size(max = 40) String code, @NotBlank @Size(max = 100) String publicKey, @Size(max = 200) String model) {}
    public record SignInBody(@NotNull UUID deviceId, @NotBlank(message = "Enter your staff number") @Size(max = 40) String staffNo, @NotBlank(message = "Enter your PIN") @Size(max = 12) String pin, long signedAt, @NotBlank @Size(max = 200) String signature) {}
    public record RenewBody(@NotNull UUID deviceId, @NotBlank @Size(max = 100) String refreshToken, long signedAt, @NotBlank @Size(max = 200) String signature) {}

    private final WorkerSignIn signIn;

    @PostMapping("/devices/activate")
    @Operation(summary = "Register this phone with the one-time code of a supervisor. publicKey: Ed25519, 32 bytes in base64url")
    public ResponseEntity<ApiResponse<WorkerSignIn.Registered>> activate(@Valid @RequestBody ActivateBody b) { return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(signIn.register(b.code(), b.publicKey(), b.model()))); }

    @PostMapping("/auth/worker-sessions")
    @Operation(summary = "Sign in with staff number (or phone number) and PIN. Signed: HF1, SIGN_IN, device, signedAt, staffNo, pin, one on each line")
    public ResponseEntity<ApiResponse<WorkerSignIn.Session>> signIn(@Valid @RequestBody SignInBody b) { return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(signIn.signIn(new WorkerSignIn.Proof(b.deviceId(), b.signedAt(), b.signature()), b.staffNo(), b.pin()))); }

    @PostMapping("/auth/worker-sessions/renew")
    @Operation(summary = "A new access token. The renewal token changes too. Signed: HF1, RENEW, device, signedAt, refreshToken")
    public ResponseEntity<ApiResponse<WorkerSignIn.Session>> renew(@Valid @RequestBody RenewBody b) { return ResponseEntity.ok(ApiResponse.success(signIn.renew(new WorkerSignIn.Proof(b.deviceId(), b.signedAt(), b.signature()), b.refreshToken()))); }
}
