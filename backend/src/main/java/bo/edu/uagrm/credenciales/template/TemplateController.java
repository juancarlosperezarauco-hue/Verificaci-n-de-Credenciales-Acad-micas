package bo.edu.uagrm.credenciales.template;

import bo.edu.uagrm.credenciales.credential.*;
import bo.edu.uagrm.credenciales.identity.StudentAccount;
import bo.edu.uagrm.credenciales.security.UserPrincipal;
import bo.edu.uagrm.credenciales.shared.*;

import jakarta.validation.Valid;

import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.*;

@RestController
@RequestMapping("/api/institution/templates")
public class TemplateController {
    private final TemplateService service;
    private final TenantAccess access;
    private final CredentialPdfService pdf;
    private final TemplatePreviewService previews;

    public TemplateController(
            TemplateService s,
            TenantAccess a,
            CredentialPdfService p,
            TemplatePreviewService previews) {
        service = s;
        access = a;
        pdf = p;
        this.previews = previews;
    }

    @PostMapping("/preview")
    @PreAuthorize("hasAuthority('TEMPLATE_MANAGE')")
    ResponseEntity<byte[]> draftPreview(
            @AuthenticationPrincipal UserPrincipal actor,
            @Valid @RequestBody TemplatePreviewService.Input input) {
        return PrivateDownloads.of(
                new CredentialDtos.StoredDocument(
                        previews.draft(actor, input),
                        "application/pdf",
                        "borrador-muestra-sin-validez.pdf"));
    }

    @GetMapping
    @PreAuthorize("hasAuthority('TEMPLATE_VIEW')")
    List<TemplateService.View> list(@AuthenticationPrincipal UserPrincipal p) {
        return service.list(p);
    }

    @PostMapping(value = "/word", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('TEMPLATE_MANAGE')")
    TemplateService.View word(
            @AuthenticationPrincipal UserPrincipal p,
            @RequestParam String name,
            @RequestParam String credentialType,
            @RequestParam(required = false) UUID previousVersionId,
            @RequestParam org.springframework.web.multipart.MultipartFile file)
            throws java.io.IOException {
        if (file.getSize() > WordCertificateModel.MAX_BYTES)
            throw new IllegalArgumentException("El Word supera 5 MiB.");
        return service.createWord(
                p,
                name,
                credentialType,
                previousVersionId,
                file.getBytes(),
                file.getOriginalFilename());
    }

    @GetMapping("/word/example")
    @PreAuthorize("hasAuthority('TEMPLATE_VIEW')")
    ResponseEntity<byte[]> example(@AuthenticationPrincipal UserPrincipal p) {
        access.require(p, "TEMPLATE_VIEW");
        return PrivateDownloads.of(
                new CredentialDtos.StoredDocument(
                        WordCertificateModel.example(),
                        WordCertificateModel.MIME,
                        "modelo-certificado.docx"));
    }

    @GetMapping("/{id}/word")
    @PreAuthorize("hasAuthority('TEMPLATE_VIEW')")
    ResponseEntity<byte[]> word(@AuthenticationPrincipal UserPrincipal p, @PathVariable UUID id) {
        return PrivateDownloads.of(
                new CredentialDtos.StoredDocument(
                        service.word(p, id), WordCertificateModel.MIME, "modelo-certificado.docx"));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('TEMPLATE_MANAGE')")
    TemplateService.View create(
            @AuthenticationPrincipal UserPrincipal p,
            @Valid @RequestBody TemplateService.Input input) {
        return service.create(p, input);
    }

    @PatchMapping("/{id}/active")
    @PreAuthorize("hasAuthority('TEMPLATE_MANAGE')")
    TemplateService.View active(
            @AuthenticationPrincipal UserPrincipal p,
            @PathVariable UUID id,
            @RequestBody Map<String, Boolean> input) {
        return service.activate(p, id, Boolean.TRUE.equals(input.get("active")));
    }

    @GetMapping("/{id}/preview")
    @PreAuthorize("hasAuthority('TEMPLATE_VIEW')")
    ResponseEntity<byte[]> preview(
            @AuthenticationPrincipal UserPrincipal p, @PathVariable UUID id) {
        UUID tenant = access.require(p, "TEMPLATE_VIEW");
        var template = service.require(tenant, id, null, false);
        var c =
                new Credential(
                        access.active(tenant),
                        new StudentAccount(
                                "Estudiante de muestra",
                                "BO",
                                "CI",
                                "MUESTRA",
                                LocalDate.of(2000, 1, 1),
                                "Muestra",
                                "muestra@example.invalid",
                                "unused"),
                        template.getCredentialType(),
                        "Programa de muestra");
        c.prepareVerificationCode("MUESTRA-SIN-VALIDEZ");
        return PrivateDownloads.of(
                new CredentialDtos.StoredDocument(
                        pdf.generate(c, template, "Programa de muestra", true),
                        "application/pdf",
                        "muestra-sin-validez.pdf"));
    }
}
