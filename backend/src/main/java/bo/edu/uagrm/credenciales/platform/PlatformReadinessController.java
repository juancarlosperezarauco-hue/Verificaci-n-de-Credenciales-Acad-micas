package bo.edu.uagrm.credenciales.platform;

import bo.edu.uagrm.credenciales.mail.MailDeliveryPolicy;
import bo.edu.uagrm.credenciales.security.PlatformAdminService;

import org.springframework.core.env.Environment;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Clock;
import java.time.Instant;
import java.util.*;

/** Configuration inventory, not a claim that external services or human checks passed. */
@RestController
@RequestMapping("/api/platform/operations")
@PreAuthorize("hasRole('SUPER_ADMIN')")
public class PlatformReadinessController {
    private final PlatformAdminService administrators;
    private final MailDeliveryPolicy mail;
    private final JdbcTemplate jdbc;
    private final Environment env;
    private final Clock clock;

    public PlatformReadinessController(
            PlatformAdminService administrators,
            MailDeliveryPolicy mail,
            JdbcTemplate jdbc,
            Environment env,
            Clock clock) {
        this.administrators = administrators;
        this.mail = mail;
        this.jdbc = jdbc;
        this.env = env;
        this.clock = clock;
    }

    public enum State {
        READY,
        CONFIGURED,
        ATTENTION,
        EXTERNAL_PENDING
    }

    public record Check(String id, String title, State state, String detail, String actionPath) {}

    public record Report(
            Instant checkedAt,
            long organizations,
            long eligibleReviewers,
            long pendingMail,
            long failedMail,
            List<Check> checks) {}

    @GetMapping("/readiness")
    @Transactional(readOnly = true)
    public ResponseEntity<Report> readiness() {
        long reviewers = administrators.eligibleReviewers(),
                organizations = count("select count(*) from tenants");
        long
                pending =
                        count(
                                "select count(*) from mail_outbox where state in"
                                    + " ('PENDING','PROCESSING','RETRY')"),
                failed = count("select count(*) from mail_outbox where state='FAILED'");
        long signers =
                jdbc.queryForObject(
                        "select count(*) from institutional_signers where test_only=false and"
                            + " expires_at>?",
                        Long.class,
                        java.sql.Timestamp.from(clock.instant()));
        var checks =
                List.of(
                        new Check(
                                "reviewers",
                                "Revisores de recuperación",
                                reviewers >= 3 ? State.CONFIGURED : State.ATTENTION,
                                reviewers
                                        + " cuentas activas con MFA. Se necesitan al menos tres;"
                                        + " falta comprobar que corresponden a personas distintas y"
                                        + " ensayar la recuperación con dos revisores diferentes"
                                        + " del titular.",
                                "/superadmin/administrators"),
                        new Check(
                                "mail",
                                "Correo transaccional",
                                mail.external() ? State.CONFIGURED : State.ATTENTION,
                                mail.external()
                                        ? "SMTP autenticado y TLS configurados. La conexión y la"
                                              + " entrega real deben comprobarse antes del piloto."
                                        : "Se utiliza el buzón local de pruebas. El correo externo"
                                              + " todavía no está activado.",
                                "/superadmin/mail"),
                        new Check(
                                "mail-queue",
                                "Cola de correo",
                                failed > 0 ? State.ATTENTION : State.READY,
                                pending
                                        + " mensajes pendientes y "
                                        + failed
                                        + " fallidos. No incluye destinatarios ni contenido"
                                        + " privado.",
                                "/superadmin/mail"),
                        new Check(
                                "signing",
                                "Firmas institucionales",
                                signers > 0 ? State.CONFIGURED : State.EXTERNAL_PENDING,
                                signers
                                        + " instituciones con certificado no marcado como prueba y"
                                        + " con fecha vigente. La confianza de la cadena y la"
                                        + " validez institucional requieren revisión externa.",
                                null),
                        new Check(
                                "identity-ai",
                                "Asistencia de identidad",
                                env.getProperty("app.ai.enabled", Boolean.class, false)
                                        ? State.CONFIGURED
                                        : State.ATTENTION,
                                "La asistencia OCR requiere revisión humana. La disponibilidad se"
                                    + " comprueba al procesar una solicitud; la IA generativa"
                                    + " requiere un proveedor configurado por separado.",
                                null),
                        new Check(
                                "blockchain",
                                "Anclaje blockchain",
                                env.getProperty(
                                                "app.integrations.blockchain.enabled",
                                                Boolean.class,
                                                false)
                                        ? State.CONFIGURED
                                        : State.EXTERNAL_PENDING,
                                "El anclaje EVM es opcional y utiliza una cola con reintentos."
                                    + " Configurado no significa confirmado: consulta la evidencia"
                                    + " de cada credencial. La red pública y la custodia de la"
                                    + " cartera requieren validación operativa.",
                                null),
                        new Check(
                                "push",
                                "Notificaciones móviles push",
                                State.EXTERNAL_PENDING,
                                "El centro de notificaciones está disponible. El envío push"
                                    + " requiere un proyecto Firebase y su configuración privada.",
                                null),
                        new Check(
                                "recovery",
                                "Recuperación fuera del servidor",
                                State.EXTERNAL_PENDING,
                                "Hay herramientas de respaldo cifrado y restauración aislada. La"
                                    + " copia fuera del servidor y su restauración periódica"
                                    + " requieren evidencia operativa; este panel no las verifica.",
                                null),
                        new Check(
                                "pilot",
                                "Piloto institucional y Android",
                                State.EXTERNAL_PENDING,
                                "Completa una emisión y revocación con una institución y prueba la"
                                    + " APK instalada en un teléfono físico. Estas pruebas"
                                    + " necesitan participantes.",
                                "/pilot/validation"));
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(
                        new Report(
                                clock.instant(),
                                organizations,
                                reviewers,
                                pending,
                                failed,
                                checks));
    }

    private long count(String sql) {
        return jdbc.queryForObject(sql, Long.class);
    }
}
