package bo.edu.uagrm.credenciales.academic;

import bo.edu.uagrm.credenciales.credential.CertificateFields.Field;
import bo.edu.uagrm.credenciales.credential.CredentialDeliveryMode;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.time.LocalDate;
import java.util.*;

public final class ActivityDtos {
    private ActivityDtos() {}

    public record Create(
            @NotNull UUID operationKey,
            @NotBlank @Size(max = 180) String name,
            @NotBlank
                    @Pattern(
                            regexp =
                                    "Curso|Taller|Capacitación|Seminario|Conferencia|Congreso|Jornada"
                                        + " académica|Diplomado|Webinar|Otro")
                    String kind,
            @Size(max = 80) String period) {}

    public record Activity(UUID id, String name, String kind, String period, boolean active) {}

    public record Definition(
            String credentialType,
            String title,
            UUID templateVersionId,
            List<Field> commonFields,
            CredentialDeliveryMode deliveryMode) {}

    public record Detail(Activity activity, Definition document) {}

    public record Recipient(@NotNull UUID studentId, @Size(max = 8) List<Field> fields) {}

    public record RegisterParticipants(
            @NotNull @Size(min = 1, max = 100) List<@NotNull UUID> studentIds) {}

    public record Prepare(
            @NotNull UUID operationKey,
            @NotBlank @Pattern(regexp = "DIPLOMA|CERTIFICADO|TITULO|RECONOCIMIENTO|CONSTANCIA")
                    String credentialType,
            @NotBlank @Size(max = 220) String title,
            UUID templateVersionId,
            @Size(max = 8) List<Field> commonFields,
            @NotNull @Size(min = 1, max = 100) List<@NotNull @Valid Recipient> recipients,
            CredentialDeliveryMode deliveryMode) {
        public Prepare {
            if (deliveryMode == null) deliveryMode = CredentialDeliveryMode.GENERATED;
        }
    }

    public record Preview(
            @NotBlank @Pattern(regexp = "DIPLOMA|CERTIFICADO|TITULO|RECONOCIMIENTO|CONSTANCIA")
                    String credentialType,
            @NotBlank @Size(max = 220) String title,
            UUID templateVersionId,
            @NotNull UUID studentId,
            @Size(max = 8) List<Field> commonFields,
            @Size(max = 8) List<Field> fields) {}

    public record Participant(
            UUID id,
            UUID studentId,
            String studentName,
            String status,
            LocalDate registeredOn,
            List<Field> fields) {}

    public record UpdateFields(@Size(max = 8) List<Field> fields) {}
}
