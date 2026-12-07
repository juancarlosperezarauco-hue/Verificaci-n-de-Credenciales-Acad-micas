package bo.edu.uagrm.credenciales.template;

import bo.edu.uagrm.credenciales.credential.CredentialDtos;
import bo.edu.uagrm.credenciales.security.UserPrincipal;
import bo.edu.uagrm.credenciales.shared.PrivateDownloads;

import jakarta.validation.Valid;

import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

@RestController
@RequestMapping("/api/institution/templates/assistant/word")
@PreAuthorize("hasAuthority('TEMPLATE_MANAGE')")
public class WordImportAssistantController {
    private final WordImportAssistant service;

    public WordImportAssistantController(WordImportAssistant service) {
        this.service = service;
    }

    @PostMapping(value = "/inspect", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    WordImportDesigner.Inspection inspect(
            @AuthenticationPrincipal UserPrincipal actor, @RequestPart MultipartFile file)
            throws IOException {
        return service.inspect(actor, file.getBytes(), file.getOriginalFilename());
    }

    @PostMapping(value = "/suggest", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    WordImportAssistant.Proposal suggest(
            @AuthenticationPrincipal UserPrincipal actor,
            @RequestPart MultipartFile file,
            @RequestPart("request") @Valid WordImportAssistant.Instructions request)
            throws IOException {
        return service.suggest(actor, file.getBytes(), file.getOriginalFilename(), request);
    }

    @PostMapping(value = "/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseEntity<byte[]> preview(
            @AuthenticationPrincipal UserPrincipal actor,
            @RequestPart MultipartFile file,
            @RequestPart("request") @Valid WordImportAssistant.Proposal request)
            throws IOException {
        return PrivateDownloads.of(
                new CredentialDtos.StoredDocument(
                        service.preview(
                                actor, file.getBytes(), file.getOriginalFilename(), request),
                        "application/pdf",
                        "muestra-word-adaptado.pdf"));
    }

    @PostMapping(value = "/save", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    TemplateService.View save(
            @AuthenticationPrincipal UserPrincipal actor,
            @RequestPart MultipartFile file,
            @RequestPart("request") @Valid WordImportAssistant.Proposal request)
            throws IOException {
        return service.save(actor, file.getBytes(), file.getOriginalFilename(), request);
    }
}
