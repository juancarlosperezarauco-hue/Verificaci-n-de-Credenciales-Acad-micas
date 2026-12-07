package bo.edu.uagrm.credenciales.template;

import bo.edu.uagrm.credenciales.security.UserPrincipal;
import bo.edu.uagrm.credenciales.shared.TenantAccess;
import bo.edu.uagrm.credenciales.tenant.Tenant;

import jakarta.validation.Valid;
import jakarta.validation.Validator;
import jakarta.validation.constraints.*;

import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class WordImportAssistant {
    public record Instructions(
            @NotBlank @Pattern(regexp = "CERTIFICADO|DIPLOMA|RECONOCIMIENTO|CONSTANCIA|TITULO")
                    String credentialType,
            @NotBlank @Size(min = 5, max = 1200) String instructions,
            @NotNull @Valid WordImportDesigner.Selection selection,
            boolean preserveFormat,
            boolean useSelectedText) {
        @Override
        public String toString() {
            return "WordImportInstructions[private]";
        }
    }

    public record Proposal(
            @NotNull @Valid CertificateAssistantService.Draft draft,
            @NotBlank @Pattern(regexp = "[0-9a-f]{64}") String sourceHash,
            @NotNull @Valid WordImportDesigner.Selection selection,
            boolean preserveFormat) {}

    private final TenantAccess access;
    private final CertificateAssistantClient client;
    private final CertificateAssistantService assistant;
    private final Validator validator;

    public WordImportAssistant(
            TenantAccess access,
            CertificateAssistantClient client,
            CertificateAssistantService assistant,
            Validator validator) {
        this.access = access;
        this.client = client;
        this.assistant = assistant;
        this.validator = validator;
    }

    public WordImportDesigner.Inspection inspect(
            UserPrincipal actor, byte[] file, String filename) {
        tenant(actor);
        filename(file, filename);
        return WordImportDesigner.inspect(file, filename.replaceAll("[^\\p{L}\\p{N} ._-]", "_"));
    }

    public Proposal suggest(UserPrincipal actor, byte[] file, String filename, Instructions input) {
        var tenant = tenant(actor);
        inspect(actor, file, filename);
        if (input == null || !validator.validate(input).isEmpty())
            throw new IllegalArgumentException("Revisa los datos de adaptación del Word.");
        var context = WordImportDesigner.context(file, input.selection(), input.useSelectedText());
        var fingerprint = CertificateAssistantService.fingerprint(tenant);
        var plan =
                client.suggest(
                        Map.of(
                                "institution",
                                Map.of(
                                        "name",
                                        tenant.getName(),
                                        "kind",
                                        tenant.getInstitutionType().name(),
                                        "primaryColor",
                                        tenant.getPrimaryColor(),
                                        "secondaryColor",
                                        tenant.getSecondaryColor(),
                                        "accentColor",
                                        tenant.getAccentColor()),
                                "credentialType",
                                input.credentialType(),
                                "instructions",
                                input.instructions().strip(),
                                "operation",
                                "ADAPT",
                                "sourceFormat",
                                "DOCX",
                                "sourceContext",
                                context));
        var draft =
                new CertificateAssistantService.Draft(
                        null,
                        fingerprint,
                        input.credentialType(),
                        plan.name(),
                        plan.heading(),
                        plan.bodyText(),
                        input.preserveFormat()
                                ? (String) context.get("orientation")
                                : plan.orientation(),
                        input.preserveFormat() ? (String) context.get("font") : plan.font());
        assistant.validate(draft);
        if (!fingerprint.equals(CertificateAssistantService.fingerprint(tenant(actor))))
            throw TenantAccess.conflict();
        return new Proposal(
                draft, WordImportDesigner.hash(file), input.selection(), input.preserveFormat());
    }

    public byte[] preview(UserPrincipal actor, byte[] file, String filename, Proposal proposal) {
        byte[] word = adapt(actor, file, filename, proposal);
        return assistant.importedPreview(actor, proposal.draft(), word);
    }

    public TemplateService.View save(
            UserPrincipal actor, byte[] file, String filename, Proposal proposal) {
        byte[] word = adapt(actor, file, filename, proposal);
        return assistant.saveImported(actor, proposal.draft(), word);
    }

    private byte[] adapt(UserPrincipal actor, byte[] file, String filename, Proposal proposal) {
        var tenant = tenant(actor);
        inspect(actor, file, filename);
        if (proposal == null || !validator.validate(proposal).isEmpty())
            throw new IllegalArgumentException("La propuesta Word contiene opciones inválidas.");
        if (proposal.draft().sourceId() != null
                || !WordImportDesigner.hash(file).equals(proposal.sourceHash())
                || !CertificateAssistantService.fingerprint(tenant)
                        .equals(proposal.draft().brandFingerprint())) throw TenantAccess.conflict();
        assistant.validate(proposal.draft());
        var format = WordImportDesigner.inspect(file, filename);
        if (proposal.preserveFormat()
                && (!format.orientation().equals(proposal.draft().orientation())
                        || !format.font().equals(proposal.draft().font())))
            throw new IllegalArgumentException(
                    "Desactiva Conservar formato para cambiar la orientación o tipografía de la"
                        + " propuesta.");
        return WordImportDesigner.adapt(
                file, proposal.selection(), proposal.draft().plan(), proposal.preserveFormat());
    }

    private Tenant tenant(UserPrincipal actor) {
        return access.active(access.require(actor, "TEMPLATE_MANAGE"));
    }

    private void filename(byte[] bytes, String name) {
        if (name == null
                || name.length() > 255
                || !name.toLowerCase(Locale.ROOT).endsWith(".docx")
                || bytes == null
                || bytes.length > WordCertificateModel.MAX_BYTES)
            throw new IllegalArgumentException("Selecciona un Word .docx de hasta 5 MiB.");
    }
}
