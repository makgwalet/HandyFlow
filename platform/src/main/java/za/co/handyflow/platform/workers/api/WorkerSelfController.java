package za.co.handyflow.platform.workers.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.WorkerToken;
import za.co.handyflow.platform.workers.application.WorkerSignIn;

/** For the person who is signed in to an app. */
@RestController
@RequestMapping("/api/v1/worker")
@RequiredArgsConstructor
@Tag(name = "Field workers: signing in")
public class WorkerSelfController {

    public record PinBody(@NotBlank(message = "Enter your PIN") String pin, @NotBlank(message = "Choose a new PIN") String newPin) {}

    private final WorkerSignIn signIn;

    @PostMapping("/pin")
    @PreAuthorize("hasAuthority('WORKER_APP')")
    @Operation(summary = "Choose a new PIN. Renew the session afterwards: the rights come with the new token")
    public ResponseEntity<ApiResponse<Void>> pin(@Valid @RequestBody PinBody b, @RequestAttribute(WorkerToken.ATTRIBUTE) WorkerToken token) {
        signIn.changePin(TenantContext.getCurrentUserId(), token, b.pin(), b.newPin());
        return ResponseEntity.ok(ApiResponse.success("Your PIN was changed", null));
    }

    @PostMapping("/sign-out")
    @PreAuthorize("hasAuthority('WORKER_APP')")
    @Operation(summary = "End this session. Send what was saved first")
    public ResponseEntity<ApiResponse<Void>> signOut(@RequestAttribute(WorkerToken.ATTRIBUTE) WorkerToken token) {
        signIn.signOut(token);
        return ResponseEntity.ok(ApiResponse.success("Signed out", null));
    }
}
