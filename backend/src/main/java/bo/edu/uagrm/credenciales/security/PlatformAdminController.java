package bo.edu.uagrm.credenciales.security;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
public class PlatformAdminController {
    private final PlatformAdminService service;

    public PlatformAdminController(PlatformAdminService service) {
        this.service = service;
    }

    public record Invite(
            @NotBlank @Size(min = 3, max = 180) String name,
            @NotBlank @Email @Size(max = 180) String email,
            boolean identityConfirmed,
            @NotBlank @Size(max = 128) String password,
            @NotBlank @Pattern(regexp = "[0-9]{6}") String code) {
        @Override
        public String toString() {
            return "PlatformAdminInvite[redacted]";
        }
    }

    public record Authorize(
            @NotBlank @Size(max = 128) String password,
            @NotBlank @Pattern(regexp = "[0-9]{6}") String code) {
        @Override
        public String toString() {
            return "PlatformAdminAuthorize[redacted]";
        }
    }

    public record StatusChange(
            @NotNull Boolean active,
            @NotBlank @Size(max = 128) String password,
            @NotBlank @Pattern(regexp = "[0-9]{6}") String code) {
        @Override
        public String toString() {
            return "PlatformAdminStatus[redacted]";
        }
    }

    public record Proof(
            @NotNull UUID id,
            @NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{43}") String activationToken) {
        @Override
        public String toString() {
            return "PlatformAdminProof[redacted]";
        }
    }

    public record Setup(
            @NotNull UUID id,
            @NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{43}") String activationToken,
            @NotBlank @Size(min = 10, max = 72) String password) {
        @Override
        public String toString() {
            return "PlatformAdminSetup[redacted]";
        }
    }

    public record Confirm(
            @NotNull UUID id,
            @NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{43}") String activationToken,
            @NotBlank @Size(min = 10, max = 72) String password,
            @NotBlank @Size(max = 64) String code) {
        @Override
        public String toString() {
            return "PlatformAdminConfirm[redacted]";
        }
    }

    @GetMapping("/api/platform/security/administrators")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    ResponseEntity<PlatformAdminService.Directory> list(
            @AuthenticationPrincipal UserPrincipal user,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        return noStore(service.list(user, page, size));
    }

    @PostMapping("/api/platform/security/administrators/invitations")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    ResponseEntity<PlatformAdminService.Ticket> invite(
            @AuthenticationPrincipal UserPrincipal user, @Valid @RequestBody Invite body) {
        return noStore(
                service.invite(
                        user,
                        body.name(),
                        body.email(),
                        body.identityConfirmed(),
                        body.password(),
                        body.code()));
    }

    @PostMapping("/api/platform/security/administrators/invitations/{id}/revoke")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    ResponseEntity<Void> revoke(
            @AuthenticationPrincipal UserPrincipal user,
            @PathVariable UUID id,
            @Valid @RequestBody Authorize body) {
        service.revoke(user, id, body.password(), body.code());
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    @PostMapping("/api/platform/security/administrators/{id}/status")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    ResponseEntity<Void> status(
            @AuthenticationPrincipal UserPrincipal user,
            @PathVariable UUID id,
            @Valid @RequestBody StatusChange body) {
        service.setActive(user, id, body.active(), body.password(), body.code());
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    @PostMapping("/api/auth/platform-invitations/inspect")
    ResponseEntity<PlatformAdminService.Inspection> inspect(@Valid @RequestBody Proof body) {
        return noStore(
                service.inspect(body.id(), body.activationToken())
                        .orElseThrow(PlatformAdminController::invalid));
    }

    @PostMapping("/api/auth/platform-invitations/setup")
    ResponseEntity<MfaService.Setup> setup(@Valid @RequestBody Setup body) {
        return noStore(
                service.setup(body.id(), body.activationToken(), body.password())
                        .orElseThrow(PlatformAdminController::invalid));
    }

    @PostMapping("/api/auth/platform-invitations/confirm")
    ResponseEntity<MfaService.Enabled> confirm(@Valid @RequestBody Confirm body) {
        return noStore(
                service.confirm(body.id(), body.activationToken(), body.password(), body.code())
                        .orElseThrow(PlatformAdminController::invalid));
    }

    private static BadCredentialsException invalid() {
        return new BadCredentialsException(
                "No se pudo validar la invitación. Comprueba el código privado, su vigencia y los datos de activación.");
    }

    private static <T> ResponseEntity<T> noStore(T value) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(value);
    }
}
