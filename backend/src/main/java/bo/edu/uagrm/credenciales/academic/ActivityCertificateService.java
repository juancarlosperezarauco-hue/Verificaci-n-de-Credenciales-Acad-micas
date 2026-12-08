package bo.edu.uagrm.credenciales.academic;

import bo.edu.uagrm.credenciales.audit.*;
import bo.edu.uagrm.credenciales.consent.ConsentService;
import bo.edu.uagrm.credenciales.credential.*;
import bo.edu.uagrm.credenciales.security.UserPrincipal;
import bo.edu.uagrm.credenciales.shared.*;
import bo.edu.uagrm.credenciales.template.*;

import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.persistence.*;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.*;
import java.util.*;

@Service
@Transactional
public class ActivityCertificateService {
    private final EntityManager em;
    private final TenantAccess access;
    private final ConsentService consents;
    private final TemplateService templates;
    private final CredentialPdfService pdf;
    private final AuditTrail audit;
    private final Clock clock;
    private final ObjectMapper json;

    public ActivityCertificateService(
            EntityManager em,
            TenantAccess access,
            ConsentService consents,
            TemplateService templates,
            CredentialPdfService pdf,
            AuditTrail audit,
            Clock clock,
            ObjectMapper json) {
        this.em = em;
        this.access = access;
        this.consents = consents;
        this.templates = templates;
        this.pdf = pdf;
        this.audit = audit;
        this.clock = clock;
        this.json = json;
    }

    private UUID tenant(UserPrincipal p, String... permissions) {
        for (String permission : permissions)
            if (p.permissions().contains(permission)) return access.require(p, permission);
        throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }

    private AcademicProgram activity(UUID tenant, UUID id, boolean lock) {
        var rows =
                em.createQuery(
                                "select p from AcademicProgram p where p.id=:id and p.tenantId=:t",
                                AcademicProgram.class)
                        .setParameter("id", id)
                        .setParameter("t", tenant)
                        .getResultList();
        if (rows.isEmpty()) throw TenantAccess.missing();
        var row = rows.getFirst();
        if (lock) em.lock(row, LockModeType.PESSIMISTIC_WRITE);
        return row;
    }

    private ActivityDtos.Activity view(AcademicProgram p) {
        return new ActivityDtos.Activity(p.id, p.name, p.kind, p.period, p.active);
    }

    @Transactional(readOnly = true)
    public ResultPage<ActivityDtos.Activity> list(UserPrincipal p, int page, int size) {
        ResultPage.validate(page, size);
        UUID t =
                tenant(
                        p,
                        "ACADEMIC_VIEW",
                        "CREDENTIAL_VIEW",
                        "CREDENTIAL_CREATE",
                        "ACADEMIC_MANAGE");
        var rows =
                em.createQuery(
                                "select p from AcademicProgram p where p.tenantId=:t order by"
                                    + " p.createdAt desc,p.id",
                                AcademicProgram.class)
                        .setParameter("t", t)
                        .setFirstResult(Math.multiplyExact(page, size))
                        .setMaxResults(size)
                        .getResultList();
        long count =
                em.createQuery(
                                "select count(p) from AcademicProgram p where p.tenantId=:t",
                                Long.class)
                        .setParameter("t", t)
                        .getSingleResult();
        return new ResultPage<>(rows.stream().map(this::view).toList(), count, page, size);
    }

    public ActivityDtos.Activity create(UserPrincipal p, ActivityDtos.Create input) {
        UUID t = tenant(p, "CREDENTIAL_CREATE", "ACADEMIC_MANAGE");
        // One institution row serializes repeated creation keys, including concurrent requests.
        var owner = access.active(t);
        em.lock(owner, LockModeType.PESSIMISTIC_WRITE);
        String period =
                input.period() == null || input.period().isBlank()
                        ? Integer.toString(
                                LocalDate.now(clock.withZone(ZoneId.of("America/La_Paz")))
                                        .getYear())
                        : input.period().strip();
        var previous =
                em.createQuery(
                                "select p from AcademicProgram p where p.tenantId=:t and"
                                    + " p.creationKey=:key",
                                AcademicProgram.class)
                        .setParameter("t", t)
                        .setParameter("key", input.operationKey())
                        .getResultList();
        if (!previous.isEmpty()) {
            var row = previous.getFirst();
            if (!row.name.equals(input.name().strip())
                    || !row.kind.equals(input.kind())
                    || !row.period.equals(period)) throw TenantAccess.conflict();
            return view(row);
        }
        var row = new AcademicProgram();
        row.id = UUID.randomUUID();
        row.tenantId = t;
        row.name = input.name().strip();
        row.kind = input.kind();
        row.period = period;
        row.createdAt = clock.instant();
        row.creationKey = input.operationKey();
        em.persist(row);
        audit.record(AuditAction.ACADEMIC_PROGRAM_UPDATED, t, AuditTrail.Resource.ACADEMIC, row.id);
        return view(row);
    }

    @Transactional(readOnly = true)
    public ActivityDtos.Detail detail(UserPrincipal p, UUID id) {
        UUID t =
                tenant(
                        p,
                        "ACADEMIC_VIEW",
                        "CREDENTIAL_VIEW",
                        "CREDENTIAL_CREATE",
                        "ACADEMIC_MANAGE");
        var a = activity(t, id, false);
        var batches =
                em.createQuery(
                                "select b from ActivityIssuanceBatch b where b.tenantId=:t and"
                                    + " b.programId=:id order by b.createdAt desc,b.id",
                                ActivityIssuanceBatch.class)
                        .setParameter("t", t)
                        .setParameter("id", id)
                        .setMaxResults(1)
                        .getResultList();
        ActivityDtos.Definition definition =
                batches.isEmpty()
                        ? new ActivityDtos.Definition(
                                "CERTIFICADO",
                                a.name,
                                null,
                                List.of(),
                                CredentialDeliveryMode.GENERATED)
                        : definition(batches.getFirst());
        return new ActivityDtos.Detail(view(a), definition);
    }

    private ActivityDtos.Definition definition(ActivityIssuanceBatch b) {
        return new ActivityDtos.Definition(
                b.credentialType,
                b.documentTitle,
                b.templateVersionId,
                CertificateFields.decode(b.commonFields),
                b.deliveryMode);
    }

    @Transactional(readOnly = true)
    public List<ActivityDtos.Participant> participants(UserPrincipal p, UUID id) {
        UUID t = tenant(p, "STUDENT_VIEW");
        activity(t, id, false);
        return em
                .createQuery(
                        "select r,s.fullName from AcademicRecord r join StudentAccount s on"
                            + " s.id=r.studentId where r.tenantId=:t and r.programId=:id and"
                            + " s.active=true and exists(select c.id from StudentConsent c where"
                            + " c.student.id=r.studentId and c.tenant.id=:t and c.usedAt is not"
                            + " null and c.revokedAt is null) order by r.createdAt desc,r.id",
                        Object[].class)
                .setParameter("t", t)
                .setParameter("id", id)
                .setMaxResults(100)
                .getResultList()
                .stream()
                .map(row -> {
                    var r = (AcademicRecord) row[0];
                    return new ActivityDtos.Participant(
                            r.id,
                            r.studentId,
                            (String) row[1],
                            r.status.name(),
                            r.enrolledOn,
                            CertificateFields.decode(r.additionalFields));
                })
                .toList();
    }

    private DocumentTemplate template(UserPrincipal p, UUID tenant, UUID id, String type) {
        if (id == null) return null;
        access.require(p, "TEMPLATE_VIEW");
        return templates.require(tenant, id, type, true);
    }

    public List<ActivityDtos.Participant> registerParticipants(
            UserPrincipal p, UUID id, ActivityDtos.RegisterParticipants input) {
        UUID t = access.require(p, "CREDENTIAL_CREATE");
        access.require(p, "STUDENT_VIEW");
        access.active(t);
        var a = activity(t, id, true);
        if (!a.active) throw new IllegalArgumentException("La actividad está archivada.");
        if (new HashSet<>(input.studentIds()).size() != input.studentIds().size())
            throw new IllegalArgumentException("Selecciona cada estudiante una sola vez.");
        var result = new ArrayList<ActivityDtos.Participant>();
        for (var studentId : input.studentIds().stream().sorted().toList()) {
            access.linked(studentId, t, true);
            var student = consents.authorizedStudent(t, studentId);
            var record = register(t, a.id, studentId, true);
            result.add(
                    new ActivityDtos.Participant(
                            record.id,
                            record.studentId,
                            student.getFullName(),
                            record.status.name(),
                            record.enrolledOn,
                            CertificateFields.decode(record.additionalFields)));
        }
        em.flush();
        return List.copyOf(result);
    }

    private AcademicRecord register(
            UUID tenant, UUID program, UUID student, boolean auditCreation) {
        var existing =
                em.createQuery(
                                "select r from AcademicRecord r where r.tenantId=:t and"
                                    + " r.studentId=:s and r.programId=:a",
                                AcademicRecord.class)
                        .setParameter("t", tenant)
                        .setParameter("s", student)
                        .setParameter("a", program)
                        .getResultList();
        if (!existing.isEmpty()) {
            var record = existing.getFirst();
            em.lock(record, LockModeType.PESSIMISTIC_WRITE);
            if (record.status == AcademicRecord.Status.WITHDRAWN)
                throw new IllegalArgumentException(
                        "Un estudiante está retirado de la actividad. Revisa su participación.");
            return record;
        }
        var record = new AcademicRecord();
        record.id = UUID.randomUUID();
        record.tenantId = tenant;
        record.studentId = student;
        record.programId = program;
        record.registrationCode = "ACT-" + record.id.toString().replace("-", "");
        record.enrolledOn = LocalDate.now(clock.withZone(ZoneId.of("America/La_Paz")));
        record.status = AcademicRecord.Status.ENROLLED;
        record.createdAt = clock.instant();
        em.persist(record);
        if (auditCreation)
            audit.record(
                    AuditAction.ACADEMIC_RECORD_UPDATED,
                    tenant,
                    AuditTrail.Resource.ACADEMIC,
                    record.id);
        return record;
    }

    @Transactional(readOnly = true)
    public byte[] preview(UserPrincipal p, UUID activityId, ActivityDtos.Preview input) {
        UUID t = tenant(p, "CREDENTIAL_CREATE");
        var a = activity(t, activityId, false);
        if (!a.active) throw new IllegalArgumentException("La actividad está archivada.");
        access.linked(input.studentId(), t, false);
        var student = consents.authorizedStudent(t, input.studentId());
        var model = template(p, t, input.templateVersionId(), input.credentialType());
        var c =
                new Credential(
                        access.active(t), student, input.credentialType(), input.title().strip());
        c.configureActivity(
                a.id,
                UUID.randomUUID(),
                UUID.randomUUID(),
                a.name,
                CertificateFields.merge(input.commonFields(), input.fields()),
                input.templateVersionId());
        c.prepareVerificationCode("MUESTRA-SIN-VALIDEZ");
        return pdf.generate(c, model, a.name, true);
    }

    public List<CredentialDtos.Response> prepare(
            UserPrincipal p, UUID activityId, ActivityDtos.Prepare input) {
        UUID t = tenant(p, "CREDENTIAL_CREATE");
        var a = activity(t, activityId, true);
        var common = CertificateFields.normalize(input.commonFields());
        var recipients =
                input.recipients().stream()
                        .map(r ->
                                new ActivityDtos.Recipient(
                                        r.studentId(), CertificateFields.normalize(r.fields())))
                        .sorted(Comparator.comparing(r -> r.studentId().toString()))
                        .toList();
        if (recipients.stream().map(ActivityDtos.Recipient::studentId).distinct().count()
                != recipients.size())
            throw new IllegalArgumentException("Selecciona cada estudiante una sola vez.");
        if (input.deliveryMode() == CredentialDeliveryMode.ATTACHED
                && (input.templateVersionId() != null
                        || !common.isEmpty()
                        || recipients.stream().anyMatch(r -> !r.fields().isEmpty())))
            throw new IllegalArgumentException(
                    "Los PDF terminados no utilizan plantillas ni datos adicionales de"
                        + " generación.");
        String hash =
                hash(
                        new ActivityDtos.Prepare(
                                input.operationKey(),
                                input.credentialType(),
                                input.title().strip(),
                                input.templateVersionId(),
                                common,
                                recipients,
                                input.deliveryMode()));
        var previous =
                em.createQuery(
                                "select b from ActivityIssuanceBatch b where b.tenantId=:t and"
                                    + " b.operationKey=:key",
                                ActivityIssuanceBatch.class)
                        .setParameter("t", t)
                        .setParameter("key", input.operationKey())
                        .getResultList();
        if (!previous.isEmpty()) {
            var b = previous.getFirst();
            if (!b.programId.equals(activityId)
                    || !b.createdBy.equals(p.userId())
                    || !b.payloadHash.equals(hash)) throw TenantAccess.conflict();
            // Revalidate current consent even for a retry; never disclose a withdrawn identity.
            for (var r : recipients) access.linked(r.studentId(), t, true);
            return em
                    .createQuery(
                            "select c from Credential c where c.activityBatchId=:batch and"
                                + " c.tenant.id=:t order by c.id",
                            Credential.class)
                    .setParameter("batch", b.id)
                    .setParameter("t", t)
                    .getResultList()
                    .stream()
                    .map(CredentialDtos.Response::from)
                    .toList();
        }
        if (!a.active) throw new IllegalArgumentException("La actividad está archivada.");
        template(p, t, input.templateVersionId(), input.credentialType());
        var batch = new ActivityIssuanceBatch();
        batch.id = UUID.randomUUID();
        batch.tenantId = t;
        batch.programId = a.id;
        batch.operationKey = input.operationKey();
        batch.payloadHash = hash;
        batch.createdBy = p.userId();
        batch.createdAt = clock.instant();
        batch.credentialType = input.credentialType();
        batch.documentTitle = input.title().strip();
        batch.templateVersionId = input.templateVersionId();
        batch.commonFields = CertificateFields.encode(common);
        batch.deliveryMode = input.deliveryMode();
        em.persist(batch);
        var result = new ArrayList<CredentialDtos.Response>();
        for (var r : recipients) {
            access.linked(r.studentId(), t, true);
            var student = consents.authorizedStudent(t, r.studentId());
            var fields = CertificateFields.merge(common, r.fields());
            var record = register(t, a.id, r.studentId(), false);
            if (input.deliveryMode() == CredentialDeliveryMode.GENERATED)
                record.additionalFields = CertificateFields.encode(r.fields());
            var c =
                    new Credential(
                            access.active(t),
                            student,
                            input.credentialType(),
                            input.title().strip());
            c.configureActivity(
                    a.id,
                    record.id,
                    batch.id,
                    a.name,
                    fields,
                    input.templateVersionId(),
                    input.deliveryMode());
            em.persist(c);
            audit.record(
                    AuditAction.ACADEMIC_RECORD_UPDATED,
                    t,
                    AuditTrail.Resource.ACADEMIC,
                    record.id);
            audit.record(
                    AuditAction.CREDENTIAL_CREATED, t, AuditTrail.Resource.CREDENTIAL, c.getId());
            result.add(CredentialDtos.Response.from(c));
        }
        em.flush();
        return List.copyOf(result);
    }

    private String hash(Object value) {
        try {
            var payload = json.valueToTree(value);
            if (value instanceof ActivityDtos.Prepare p
                    && p.deliveryMode() == CredentialDeliveryMode.GENERATED)
                ((com.fasterxml.jackson.databind.node.ObjectNode) payload).remove("deliveryMode");
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(
                                            json.writeValueAsString(payload)
                                                    .getBytes(StandardCharsets.UTF_8)));
        } catch (Exception error) {
            throw new IllegalStateException("No se pudo preparar la operación.");
        }
    }
}
