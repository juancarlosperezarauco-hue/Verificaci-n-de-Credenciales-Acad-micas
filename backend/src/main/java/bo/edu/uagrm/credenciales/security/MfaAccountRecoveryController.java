package bo.edu.uagrm.credenciales.security;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.UUID;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
public class MfaAccountRecoveryController {
    private final MfaAccountRecoveryService service;
    public MfaAccountRecoveryController(MfaAccountRecoveryService service){this.service=service;}
    public record Start(@NotBlank @Size(max=128) String challengeToken,@NotNull MfaAccountRecovery.Reason reason){
        @Override public String toString(){return "RecoveryStart[redacted]";}
    }
    public record Proof(@NotNull UUID id,@NotBlank @Pattern(regexp="[A-Za-z0-9_-]{43}") String recoveryToken,
            @Size(max=128) String password,@Size(max=64) String code){
        @Override public String toString(){return "RecoveryProof[redacted]";}
    }
    public record Review(@NotNull MfaAccountRecoveryReview.Decision decision,MfaAccountRecoveryReview.Method method,
            boolean identityConfirmed,@NotBlank @Size(max=128) String password){
        @Override public String toString(){return "RecoveryReview[redacted]";}
    }
    @PostMapping("/api/auth/mfa/account-recovery/request")
    ResponseEntity<MfaAccountRecoveryService.Ticket> request(@Valid @RequestBody Start body){
        return privateResponse(service.request(body.challengeToken(),body.reason()).orElseThrow(MfaAccountRecoveryController::invalid));
    }
    @PostMapping("/api/auth/mfa/account-recovery/status")
    ResponseEntity<MfaAccountRecoveryService.Progress> status(@Valid @RequestBody Proof body){
        return privateResponse(service.status(body.id(),body.recoveryToken()).orElseThrow(MfaAccountRecoveryController::invalid));
    }
    @PostMapping("/api/auth/mfa/account-recovery/setup")
    ResponseEntity<MfaService.Setup> setup(@Valid @RequestBody Proof body){
        requirePassword(body);return privateResponse(service.setup(body.id(),body.recoveryToken(),body.password()).orElseThrow(MfaAccountRecoveryController::invalid));
    }
    @PostMapping("/api/auth/mfa/account-recovery/confirm")
    ResponseEntity<MfaService.Enabled> confirm(@Valid @RequestBody Proof body){
        requirePassword(body);if(body.code()==null||body.code().isBlank())throw invalid();
        return privateResponse(service.confirm(body.id(),body.recoveryToken(),body.password(),body.code()).orElseThrow(MfaAccountRecoveryController::invalid));
    }
    @PostMapping("/api/auth/mfa/account-recovery/cancel")
    ResponseEntity<Void> cancel(@Valid @RequestBody Proof body){
        requirePassword(body);if(!service.cancel(body.id(),body.recoveryToken(),body.password()))throw invalid();
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }
    @GetMapping("/api/platform/security/mfa-account-recovery") @PreAuthorize("hasRole('SUPER_ADMIN')")
    ResponseEntity<MfaAccountRecoveryService.Cases> cases(@AuthenticationPrincipal UserPrincipal user,
            @RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="10") int size){
        return privateResponse(service.list(user,page,size));
    }
    @PostMapping("/api/platform/security/mfa-account-recovery/{id}/reviews") @PreAuthorize("hasRole('SUPER_ADMIN')")
    ResponseEntity<MfaAccountRecoveryService.Progress> review(@AuthenticationPrincipal UserPrincipal user,
            @PathVariable UUID id,@Valid @RequestBody Review body){
        return privateResponse(service.review(user,id,body.decision(),body.method(),body.identityConfirmed(),body.password()));
    }
    private static void requirePassword(Proof proof){if(proof.password()==null||proof.password().isBlank())throw invalid();}
    private static BadCredentialsException invalid(){return new BadCredentialsException("No se pudo validar la recuperación. Comprueba tu código privado, contraseña y estado de la solicitud.");}
    private static <T> ResponseEntity<T> privateResponse(T data){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(data);}
}
