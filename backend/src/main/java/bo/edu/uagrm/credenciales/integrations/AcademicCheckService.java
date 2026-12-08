package bo.edu.uagrm.credenciales.integrations;

import bo.edu.uagrm.credenciales.audit.*;
import bo.edu.uagrm.credenciales.credential.*;

import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.validation.constraints.*;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Explainable checks assist a reviewer. They never label a person a fraudster or issue a document.
 */
@Service
public class AcademicCheckService {
    public record Facts(
            LocalDate recordedOn,
            LocalDate calendarStart,
            LocalDate calendarEnd,
            @NotNull @Size(max = 50) Set<@NotBlank @Size(max = 80) String> requiredPrerequisites,
            @NotNull @Size(max = 50)
                    Set<@NotBlank @Size(max = 80) String> completedPrerequisites) {}

    public record Alert(String code, String detail) {}

    public record Assessment(
            String engine,
            String evidenceSource,
            List<Alert> alerts,
            boolean reviewRequired,
            String statisticalModelState) {}

    private final JdbcTemplate jdbc;
    private final IntegrationSettings settings;
    private final ObjectMapper json;
    private final AuditTrail audit;
    private final Clock clock;
    private final bo.edu.uagrm.credenciales.shared.TenantAccess access;

    public AcademicCheckService(
            JdbcTemplate jdbc,
            IntegrationSettings settings,
            ObjectMapper json,
            AuditTrail audit,
            Clock clock,
            bo.edu.uagrm.credenciales.shared.TenantAccess access) {
        this.jdbc = jdbc;
        this.settings = settings;
        this.json = json;
        this.audit = audit;
        this.clock = clock;
        this.access = access;
    }

    @Transactional
    public Assessment assess(Credential c, Facts facts) {
        if (c.getStudentAccount() != null)
            access.linked(c.getStudentAccount().getId(), c.getTenant().getId(), false);
        if ((facts.calendarStart() == null) != (facts.calendarEnd() == null)
                || (facts.calendarStart() != null
                        && facts.calendarStart().isAfter(facts.calendarEnd())))
            throw new IllegalArgumentException("Indica un calendario completo y ordenado.");
        List<Alert> alerts = new ArrayList<>();
        var rows =
                c.getActivityRecordId() == null
                        ? List.<Map<String, Object>>of()
                        : jdbc.queryForList(
                                "select enrolled_on,completed_on,status from academic_records where"
                                        + " id=? and tenant_id=?",
                                c.getActivityRecordId(),
                                c.getTenant().getId());
        LocalDate today = LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC),
                enrolled = null,
                completed = null;
        if (rows.isEmpty())
            alerts.add(
                    new Alert(
                            "NO_ACADEMIC_RECORD",
                            "No existe un expediente vinculado para contrastar las fechas."));
        else {
            var row = rows.getFirst();
            enrolled = ((java.sql.Date) row.get("enrolled_on")).toLocalDate();
            if (row.get("completed_on") != null)
                completed = ((java.sql.Date) row.get("completed_on")).toLocalDate();
            if ("WITHDRAWN".equals(row.get("status")))
                alerts.add(
                        new Alert("WITHDRAWN", "El expediente está retirado; requiere revisión."));
            if (completed != null && completed.isBefore(enrolled))
                alerts.add(
                        new Alert(
                                "COMPLETED_BEFORE_ENROLLMENT",
                                "La finalización es anterior a la inscripción."));
            if (enrolled.isAfter(today) || completed != null && completed.isAfter(today))
                alerts.add(new Alert("FUTURE_DATE", "El expediente contiene fechas futuras."));
        }
        LocalDate end = completed == null ? today : completed;
        long delay =
                facts.recordedOn() == null ? 0 : ChronoUnit.DAYS.between(end, facts.recordedOn());
        if (delay < 0)
            alerts.add(
                    new Alert(
                            "RECORD_BEFORE_COMPLETION",
                            "El acta declarada es anterior a la finalización."));
        if (facts.recordedOn() != null && facts.recordedOn().isAfter(today))
            alerts.add(
                    new Alert("FUTURE_RECORD", "La fecha declarada del acta está en el futuro."));
        long outside = 0;
        if (facts.calendarStart() != null) {
            if (end.isBefore(facts.calendarStart()))
                outside = ChronoUnit.DAYS.between(end, facts.calendarStart());
            if (end.isAfter(facts.calendarEnd()))
                outside = ChronoUnit.DAYS.between(facts.calendarEnd(), end);
            if (outside > 0)
                alerts.add(
                        new Alert(
                                "OUTSIDE_CALENDAR",
                                "La finalización no coincide con el calendario declarado."));
        }
        var missing = new HashSet<>(facts.requiredPrerequisites());
        missing.removeAll(facts.completedPrerequisites());
        if (!missing.isEmpty())
            alerts.add(
                    new Alert(
                            "MISSING_PREREQUISITES",
                            "Faltan "
                                    + missing.size()
                                    + " prerrequisitos declarados por el operador."));
        String model = "NOT_CONFIGURED";
        if (settings.enabled("anomaly"))
            try {
                var features =
                        Map.of(
                                "durationDays",
                                Math.clamp(
                                        enrolled == null
                                                ? 0
                                                : ChronoUnit.DAYS.between(enrolled, end),
                                        0,
                                        4000),
                                "delayDays",
                                Math.clamp(delay, -4000, 4000),
                                "missingPrerequisites",
                                missing.size(),
                                "outsideCalendarDays",
                                Math.clamp(outside, 0, 4000));
                var result =
                        json.readTree(
                                IntegrationHttp.post(
                                        settings.get("anomaly.url") + "/academic-analysis",
                                        "application/json",
                                        settings.get("anomaly.token"),
                                        json.writeValueAsBytes(Map.of("features", features)),
                                        8192));
                model = result.path("state").asText("UNAVAILABLE");
                if (!Set.of(
                                "NOT_TRAINED",
                                "SYNTHETIC_MODEL",
                                "UNVALIDATED_MODEL",
                                "MODEL_AVAILABLE")
                        .contains(model)) model = "UNAVAILABLE";
                if ("MODEL_AVAILABLE".equals(model) && result.path("anomaly").asBoolean())
                    alerts.add(
                            new Alert(
                                    "STATISTICAL_OUTLIER",
                                    "El modelo identifica un caso atípico. Un revisor debe"
                                            + " contrastarlo; no prueba fraude."));
            } catch (Exception unavailable) {
                model = "UNAVAILABLE";
            }
        audit.record(
                AuditAction.ACADEMIC_CHECKED,
                c.getTenant().getId(),
                AuditTrail.Resource.CREDENTIAL,
                c.getId());
        return new Assessment(
                "ACADEMIC_RULES_V1",
                "PLATFORM_RECORD_AND_OPERATOR_DECLARATION",
                List.copyOf(alerts),
                !alerts.isEmpty(),
                model);
    }
}
