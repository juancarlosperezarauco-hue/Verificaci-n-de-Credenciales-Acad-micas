package bo.edu.uagrm.credenciales.sharing;

import bo.edu.uagrm.credenciales.credential.CredentialDtos;
import bo.edu.uagrm.credenciales.security.UserPrincipal;
import bo.edu.uagrm.credenciales.shared.*;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.*;

@RestController
public class CredentialSharingController {
    public record Proof(@NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{43}") String token) {
        @Override
        public String toString() {
            return "CredentialShareProof[redacted]";
        }
    }

    private final CredentialSharingService service;

    public CredentialSharingController(CredentialSharingService service) {
        this.service = service;
    }

    @GetMapping("/api/me/credential-shares")
    @PreAuthorize("hasRole('STUDENT')")
    ResponseEntity<ResultPage<CredentialSharingService.Summary>> list(
            @AuthenticationPrincipal UserPrincipal actor,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        return privateResponse(service.list(actor, page, size));
    }

    @PostMapping("/api/me/credential-shares/selection")
    @PreAuthorize("hasRole('STUDENT')")
    ResponseEntity<List<CredentialSharingService.SharedCredential>> selection(
            @AuthenticationPrincipal UserPrincipal actor,
            @Valid @RequestBody CredentialSharingService.Filter filter) {
        return privateResponse(service.selection(actor, filter));
    }

    @PostMapping("/api/me/credential-shares")
    @PreAuthorize("hasRole('STUDENT')")
    ResponseEntity<CredentialSharingService.TokenIssued> create(
            @AuthenticationPrincipal UserPrincipal actor,
            @Valid @RequestBody CredentialSharingService.Create body) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .body(service.create(actor, body));
    }

    @GetMapping("/api/me/credential-shares/{id}")
    @PreAuthorize("hasRole('STUDENT')")
    ResponseEntity<CredentialSharingService.Detail> detail(
            @AuthenticationPrincipal UserPrincipal actor, @PathVariable UUID id) {
        return privateResponse(service.detail(actor, id));
    }

    @PostMapping("/api/me/credential-shares/{id}/rotate")
    @PreAuthorize("hasRole('STUDENT')")
    ResponseEntity<CredentialSharingService.TokenIssued> rotate(
            @AuthenticationPrincipal UserPrincipal actor, @PathVariable UUID id) {
        return privateResponse(service.rotate(actor, id));
    }

    @DeleteMapping("/api/me/credential-shares/{id}")
    @PreAuthorize("hasRole('STUDENT')")
    ResponseEntity<Void> revoke(
            @AuthenticationPrincipal UserPrincipal actor, @PathVariable UUID id) {
        service.revoke(actor, id);
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    @PostMapping("/api/public/credential-shares/view")
    ResponseEntity<CredentialSharingService.SharedView> view(@Valid @RequestBody Proof proof) {
        return privateResponse(service.view(proof.token()));
    }

    @PostMapping("/api/public/credential-shares/documents/{id}")
    ResponseEntity<byte[]> document(@PathVariable UUID id, @Valid @RequestBody Proof proof) {
        return PrivateDownloads.of(service.document(proof.token(), id));
    }

    @PostMapping(
            value = "/api/public/credential-shares/check-document/{id}",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseEntity<CredentialDtos.DocumentCheck> check(
            @PathVariable UUID id, @RequestParam String token, @RequestPart MultipartFile file) {
        return privateResponse(service.check(token, id, file));
    }

    private static <T> ResponseEntity<T> privateResponse(T value) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(value);
    }
}
