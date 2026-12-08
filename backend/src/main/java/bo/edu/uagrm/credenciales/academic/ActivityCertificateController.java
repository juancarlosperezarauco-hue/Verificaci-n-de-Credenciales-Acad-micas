package bo.edu.uagrm.credenciales.academic;

import bo.edu.uagrm.credenciales.credential.CredentialDtos;
import bo.edu.uagrm.credenciales.security.UserPrincipal;
import bo.edu.uagrm.credenciales.shared.ResultPage;

import jakarta.validation.Valid;

import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/institution/activities")
public class ActivityCertificateController {
    private final ActivityCertificateService service;

    public ActivityCertificateController(ActivityCertificateService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize(
            "hasAnyAuthority('ACADEMIC_VIEW','CREDENTIAL_VIEW','CREDENTIAL_CREATE','ACADEMIC_MANAGE')")
    public ResultPage<ActivityDtos.Activity> list(
            @AuthenticationPrincipal UserPrincipal p,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return service.list(p, page, size);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyAuthority('CREDENTIAL_CREATE','ACADEMIC_MANAGE')")
    public ActivityDtos.Activity create(
            @AuthenticationPrincipal UserPrincipal p,
            @Valid @RequestBody ActivityDtos.Create input) {
        return service.create(p, input);
    }

    @GetMapping("/{id}")
    @PreAuthorize(
            "hasAnyAuthority('ACADEMIC_VIEW','CREDENTIAL_VIEW','CREDENTIAL_CREATE','ACADEMIC_MANAGE')")
    public ActivityDtos.Detail detail(
            @AuthenticationPrincipal UserPrincipal p, @PathVariable UUID id) {
        return service.detail(p, id);
    }

    @GetMapping("/{id}/participants")
    @PreAuthorize("hasAuthority('STUDENT_VIEW')")
    public List<ActivityDtos.Participant> participants(
            @AuthenticationPrincipal UserPrincipal p, @PathVariable UUID id) {
        return service.participants(p, id);
    }

    @PostMapping("/{id}/preview")
    @PreAuthorize("hasAuthority('CREDENTIAL_CREATE')")
    public ResponseEntity<byte[]> preview(
            @AuthenticationPrincipal UserPrincipal p,
            @PathVariable UUID id,
            @Valid @RequestBody ActivityDtos.Preview input) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        "inline; filename=\"muestra-actividad.pdf\"")
                .contentType(MediaType.APPLICATION_PDF)
                .body(service.preview(p, id, input));
    }

    @PostMapping("/{id}/participants")
    @PreAuthorize("hasAuthority('CREDENTIAL_CREATE') and hasAuthority('STUDENT_VIEW')")
    public List<ActivityDtos.Participant> registerParticipants(
            @AuthenticationPrincipal UserPrincipal p,
            @PathVariable UUID id,
            @Valid @RequestBody ActivityDtos.RegisterParticipants input) {
        return service.registerParticipants(p, id, input);
    }

    @PostMapping("/{id}/drafts")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('CREDENTIAL_CREATE')")
    public List<CredentialDtos.Response> prepare(
            @AuthenticationPrincipal UserPrincipal p,
            @PathVariable UUID id,
            @Valid @RequestBody ActivityDtos.Prepare input) {
        return service.prepare(p, id, input);
    }
}
