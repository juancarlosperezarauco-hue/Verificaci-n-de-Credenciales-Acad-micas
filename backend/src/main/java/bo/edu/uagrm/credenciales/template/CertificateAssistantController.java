package bo.edu.uagrm.credenciales.template;

import bo.edu.uagrm.credenciales.credential.CredentialDtos;
import bo.edu.uagrm.credenciales.security.UserPrincipal;
import bo.edu.uagrm.credenciales.shared.PrivateDownloads;

import jakarta.validation.Valid;

import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/institution/templates/assistant")
@PreAuthorize("hasAuthority('TEMPLATE_MANAGE')")
public class CertificateAssistantController {
    private final CertificateAssistantService service;

    public CertificateAssistantController(CertificateAssistantService service) {
        this.service = service;
    }

    @GetMapping("/status")
    CertificateAssistantClient.Availability status(@AuthenticationPrincipal UserPrincipal p) {
        return service.status(p);
    }

    @PostMapping("/suggest")
    CertificateAssistantService.Draft suggest(
            @AuthenticationPrincipal UserPrincipal p,
            @Valid @RequestBody CertificateAssistantService.Request request) {
        return service.suggest(p, request);
    }

    @PostMapping("/preview")
    ResponseEntity<byte[]> preview(
            @AuthenticationPrincipal UserPrincipal p,
            @Valid @RequestBody CertificateAssistantService.Draft request) {
        return PrivateDownloads.of(
                new CredentialDtos.StoredDocument(
                        service.preview(p, request),
                        "application/pdf",
                        "muestra-ia-sin-validez.pdf"));
    }

    @PostMapping("/save")
    @ResponseStatus(HttpStatus.CREATED)
    TemplateService.View save(
            @AuthenticationPrincipal UserPrincipal p,
            @Valid @RequestBody CertificateAssistantService.Draft request) {
        return service.save(p, request);
    }
}
