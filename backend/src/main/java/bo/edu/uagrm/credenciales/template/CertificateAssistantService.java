package bo.edu.uagrm.credenciales.template;

import bo.edu.uagrm.credenciales.credential.*;
import bo.edu.uagrm.credenciales.identity.StudentAccount;
import bo.edu.uagrm.credenciales.security.UserPrincipal;
import bo.edu.uagrm.credenciales.shared.TenantAccess;
import bo.edu.uagrm.credenciales.storage.DocumentStoragePort;
import bo.edu.uagrm.credenciales.storage.ManagedStorage;
import bo.edu.uagrm.credenciales.tenant.*;

import jakarta.validation.Validator;
import jakarta.validation.constraints.*;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.util.*;

@Service
public class CertificateAssistantService {
    public record Request(
            UUID sourceId,
            @NotBlank @Pattern(regexp = "CERTIFICADO|DIPLOMA|RECONOCIMIENTO|CONSTANCIA|TITULO")
                    String credentialType,
            @NotBlank @Size(min = 5, max = 1200) String instructions) {
        @Override
        public String toString() {
            return "CertificateAssistantRequest[private]";
        }
    }

    public record Draft(
            UUID sourceId,
            @NotBlank @Pattern(regexp = "[0-9a-f]{64}") String brandFingerprint,
            @NotBlank @Pattern(regexp = "CERTIFICADO|DIPLOMA|RECONOCIMIENTO|CONSTANCIA|TITULO")
                    String credentialType,
            @NotBlank @Size(max = 140) String name,
            @NotBlank @Size(max = 180) String heading,
            @NotBlank @Size(min = 15, max = 1000) String bodyText,
            @NotBlank @Pattern(regexp = "LANDSCAPE|PORTRAIT") String orientation,
            @NotBlank @Pattern(regexp = "SERIF|SANS") String font) {
        @Override
        public String toString() {
            return "CertificateAssistantDraft[private]";
        }

        public CertificateAssistantClient.Plan plan() {
            return new CertificateAssistantClient.Plan(name, heading, bodyText, orientation, font);
        }
    }

    private final TenantAccess access;
    private final TemplateService templates;
    private final ManagedStorage models;
    private final DocumentStoragePort assets;
    private final CertificateAssistantClient client;
    private final CredentialPdfService pdf;
    private final Validator validator;
    private final TransactionTemplate transactions;
    private final TenantRepository tenants;

    public CertificateAssistantService(
            TenantAccess access,
            TemplateService templates,
            ManagedStorage models,
            DocumentStoragePort assets,
            CertificateAssistantClient client,
            CredentialPdfService pdf,
            Validator validator,
            PlatformTransactionManager manager,
            TenantRepository tenants) {
        this.access = access;
        this.templates = templates;
        this.models = models;
        this.assets = assets;
        this.client = client;
        this.pdf = pdf;
        this.validator = validator;
        transactions = new TransactionTemplate(manager);
        this.tenants = tenants;
    }

    public CertificateAssistantClient.Availability status(UserPrincipal p) {
        access.require(p, "TEMPLATE_MANAGE");
        return client.availability();
    }

    public Draft suggest(UserPrincipal p, Request input) {
        var tenant = access.active(access.require(p, "TEMPLATE_MANAGE"));
        var source = source(tenant.getId(), input.sourceId(), input.credentialType());
        if (source != null && source.getWordObjectKey() != null)
            InstitutionalWordDesigner.requireEditable(models.load(source.getWordObjectKey()));
        var fingerprint = fingerprint(tenant);
        var result =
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
                                source == null ? "NEW" : "ADAPT",
                                "sourceFormat",
                                source == null
                                        ? "NONE"
                                        : source.getWordObjectKey() == null ? "TEXT" : "DOCX"));
        var draft =
                new Draft(
                        input.sourceId(),
                        fingerprint,
                        input.credentialType(),
                        result.name(),
                        result.heading(),
                        result.bodyText(),
                        result.orientation(),
                        result.font());
        validate(draft);
        if (!fingerprint.equals(fingerprint(access.active(access.require(p, "TEMPLATE_MANAGE")))))
            throw TenantAccess.conflict();
        return draft;
    }

    public byte[] preview(UserPrincipal p, Draft input) {
        var tenant = checked(p, input);
        return preview(tenant, input, word(tenant, input));
    }

    public TemplateService.View save(UserPrincipal p, Draft input) {
        var tenant = checked(p, input);
        var word = word(tenant, input);
        // Conversion checks one-page layout and PDF safety before persisting any version.
        preview(tenant, input, word);
        return transactions.execute(tx -> {
            var current =
                    tenants.findLockedById(access.require(p, "TEMPLATE_MANAGE"))
                            .orElseThrow(TenantAccess::missing);
            if (!input.brandFingerprint().equals(fingerprint(current)))
                throw TenantAccess.conflict();
            source(current.getId(), input.sourceId(), input.credentialType());
            var saved =
                    templates.createWord(
                            p,
                            input.name().strip(),
                            input.credentialType(),
                            input.sourceId(),
                            word,
                            "modelo-asistido.docx");
            var row = templates.require(current.getId(), saved.id(), input.credentialType(), false);
            row.heading = input.heading().strip();
            row.bodyText = input.bodyText().strip();
            row.orientation = input.orientation();
            return templates.view(row);
        });
    }

    private Tenant checked(UserPrincipal p, Draft input) {
        validate(input);
        var tenant = access.active(access.require(p, "TEMPLATE_MANAGE"));
        source(tenant.getId(), input.sourceId(), input.credentialType());
        if (!input.brandFingerprint().equals(fingerprint(tenant))) throw TenantAccess.conflict();
        return tenant;
    }

    private DocumentTemplate source(UUID tenant, UUID id, String type) {
        return id == null ? null : templates.require(tenant, id, type, true);
    }

    private byte[] word(Tenant tenant, Draft input) {
        var source = source(tenant.getId(), input.sourceId(), input.credentialType());
        byte[] original =
                source == null || source.getWordObjectKey() == null
                        ? null
                        : models.load(source.getWordObjectKey());
        byte[] logo =
                original == null && tenant.getLogoObjectKey() != null
                        ? assets.load(tenant.getLogoObjectKey())
                        : null;
        return InstitutionalWordDesigner.design(original, input.plan(), tenant, logo);
    }

    private byte[] preview(Tenant tenant, Draft input, byte[] word) {
        var student =
                new StudentAccount(
                        "Estudiante de muestra",
                        "BO",
                        "CI",
                        "MUESTRA",
                        LocalDate.of(2000, 1, 1),
                        "Muestra",
                        "muestra@example.invalid",
                        "unused");
        var c = new Credential(tenant, student, input.credentialType(), "Documento de muestra");
        c.prepareVerificationCode("MUESTRA-SIN-VALIDEZ");
        return pdf.generateWord(c, word, "Programa de muestra", true);
    }

    byte[] importedPreview(UserPrincipal actor, Draft draft, byte[] word) {
        return preview(checked(actor, draft), draft, word);
    }

    TemplateService.View saveImported(UserPrincipal actor, Draft draft, byte[] word) {
        var tenant = checked(actor, draft);
        if (draft.sourceId() != null) throw TenantAccess.conflict();
        preview(tenant, draft, word);
        return transactions.execute(tx -> {
            var current =
                    tenants.findLockedById(access.require(actor, "TEMPLATE_MANAGE"))
                            .orElseThrow(TenantAccess::missing);
            if (!draft.brandFingerprint().equals(fingerprint(current)))
                throw TenantAccess.conflict();
            var saved =
                    templates.createWord(
                            actor,
                            draft.name().strip(),
                            draft.credentialType(),
                            null,
                            word,
                            "modelo-word-adaptado.docx");
            var row = templates.require(current.getId(), saved.id(), draft.credentialType(), false);
            row.heading = draft.heading().strip();
            row.bodyText = draft.bodyText().strip();
            row.orientation = draft.orientation();
            return templates.view(row);
        });
    }

    void validate(Draft d) {
        if (!validator.validate(d).isEmpty())
            throw new IllegalArgumentException("La propuesta contiene opciones inválidas.");
        if (d.name().contains("{{")
                || d.heading().contains("{{")
                || !d.bodyText().contains("{{programName}}"))
            throw new IllegalArgumentException(
                    "Conserva el marcador {{programName}} en el cuerpo y utiliza un título sin"
                        + " marcadores.");
        for (var text : List.of(d.name(), d.heading(), d.bodyText())) {
            if (text.contains("<")
                    || text.contains(">")
                    || text.indexOf('\0') >= 0
                    || text.matches("(?is).*https?://.*"))
                throw new IllegalArgumentException(
                        "La propuesta debe contener solamente texto sin enlaces.");
            TemplateService.validateText(text);
        }
    }

    static String fingerprint(Tenant tenant) {
        try {
            String value =
                    String.join(
                            "\n",
                            tenant.getId().toString(),
                            tenant.getName(),
                            tenant.getInstitutionType().name(),
                            tenant.getPrimaryColor(),
                            tenant.getSecondaryColor(),
                            tenant.getAccentColor(),
                            Objects.toString(tenant.getLogoObjectKey(), ""),
                            Objects.toString(tenant.getSignatoryName(), ""),
                            Objects.toString(tenant.getSignatoryTitle(), ""));
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("No se pudo comprobar la identidad visual.");
        }
    }
}
