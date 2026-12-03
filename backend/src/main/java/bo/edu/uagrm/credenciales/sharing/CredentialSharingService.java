package bo.edu.uagrm.credenciales.sharing;

import bo.edu.uagrm.credenciales.audit.*;
import bo.edu.uagrm.credenciales.credential.*;
import bo.edu.uagrm.credenciales.identity.*;
import bo.edu.uagrm.credenciales.platform.*;
import bo.edu.uagrm.credenciales.security.*;
import bo.edu.uagrm.credenciales.shared.ResultPage;
import bo.edu.uagrm.credenciales.user.UserRole;

import jakarta.validation.constraints.*;

import org.springframework.data.domain.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.time.*;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@Transactional
public class CredentialSharingService {
    public static final int MAX_ITEMS = 200, MAX_ACTIVE = 20;

    public record Create(
            @Size(max = 140) String label,
            @NotNull @Size(min = 1, max = MAX_ITEMS) List<@NotNull UUID> credentialIds,
            @Min(1) @Max(365) Integer expiresInDays) {}

    public record Filter(UUID institutionId, Integer year, @Size(max = 40) String type) {}

    public record TokenIssued(UUID id, String token, Instant expiresAt, int count) {
        @Override
        public String toString() {
            return "CredentialSharingToken[redacted]";
        }
    }

    public record Summary(
            UUID id,
            String label,
            String status,
            int count,
            Instant createdAt,
            Instant expiresAt) {}

    public record Detail(Summary share, List<SharedCredential> items) {}

    public record SharedView(List<SharedCredential> items, Instant expiresAt) {}

    public record SharedCredential(
            UUID credentialId,
            String organization,
            String institutionType,
            String institutionLogoUrl,
            String holderName,
            String credentialType,
            String title,
            String status,
            String issuerStatus,
            String verificationCode,
            Instant issuedAt,
            Instant revokedAt,
            String documentName,
            boolean signatureRecorded,
            boolean testSignature) {}

    private final CredentialShareRepository shares;
    private final StudentAccountRepository accounts;
    private final SharedCredentialQuery query;
    private final GovernanceRepository governance;
    private final CredentialDocumentService documents;
    private final CredentialVerificationService verification;
    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final AuditTrail audit;

    public CredentialSharingService(
            CredentialShareRepository shares,
            StudentAccountRepository accounts,
            SharedCredentialQuery query,
            GovernanceRepository governance,
            CredentialDocumentService documents,
            CredentialVerificationService verification,
            JdbcTemplate jdbc,
            Clock clock,
            AuditTrail audit) {
        this.shares = shares;
        this.accounts = accounts;
        this.query = query;
        this.governance = governance;
        this.documents = documents;
        this.verification = verification;
        this.jdbc = jdbc;
        this.clock = clock;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public ResultPage<Summary> list(UserPrincipal actor, int page, int size) {
        UUID student = owner(actor, false);
        ResultPage.validate(page, size);
        var rows =
                shares.findByStudentId(
                        student,
                        PageRequest.of(
                                page, size, Sort.by(Sort.Direction.DESC, "createdAt", "id")));
        var ids = rows.map(s -> s.id).toList();
        var counts = new HashMap<UUID, Integer>();
        if (!ids.isEmpty()) {
            String markers = String.join(",", Collections.nCopies(ids.size(), "?"));
            jdbc.query(
                    "select share_id,count(*) from credential_share_items where share_id in ("
                            + markers
                            + ") group by share_id",
                    rs -> {
                        counts.put(rs.getObject(1, UUID.class), rs.getInt(2));
                    },
                    ids.toArray());
        }
        return new ResultPage<>(
                rows.stream().map(s -> summary(s, counts.getOrDefault(s.id, 0))).toList(),
                rows.getTotalElements(),
                page,
                size);
    }

    @Transactional(readOnly = true)
    public List<SharedCredential> selection(UserPrincipal actor, Filter filter) {
        var rows =
                query.candidates(
                        owner(actor, false), filter.institutionId(), filter.year(), filter.type());
        if (rows.size() > MAX_ITEMS)
            throw new IllegalArgumentException(
                    "El filtro reúne más de 200 documentos. Reduce los resultados para seleccionarlos todos.");
        return views(rows);
    }

    public TokenIssued create(UserPrincipal actor, Create input) {
        UUID student = owner(actor, true);
        var ids = input.credentialIds();
        if (ids == null
                || ids.isEmpty()
                || ids.size() > MAX_ITEMS
                || new HashSet<>(ids).size() != ids.size())
            throw new IllegalArgumentException(
                    "Selecciona entre 1 y 200 credenciales distintas de tu expediente.");
        if (query.selected(student, ids).size() != ids.size())
            throw new IllegalArgumentException(
                    "La selección contiene documentos no disponibles en tu expediente.");
        if (shares.activeCount(student, clock.instant()) >= MAX_ACTIVE)
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Tienes 20 enlaces activos. Deja de compartir uno antes de crear otro.");
        var row = new CredentialShare();
        row.id = UUID.randomUUID();
        row.studentId = student;
        row.label =
                input.label() == null || input.label().isBlank()
                        ? "Selección de credenciales"
                        : input.label().strip();
        row.createdAt = clock.instant();
        row.expiresAt =
                input.expiresInDays() == null
                        ? null
                        : row.createdAt.plus(Duration.ofDays(input.expiresInDays()));
        String token = MfaCrypto.randomToken();
        row.tokenHash = hash(token);
        shares.saveAndFlush(row);
        for (int position = 0; position < ids.size(); position++)
            jdbc.update(
                    "insert into credential_share_items(share_id,student_id,credential_id,position) values(?,?,?,?)",
                    row.id,
                    student,
                    ids.get(position),
                    position);
        event(AuditAction.CREDENTIAL_SHARE_CREATED, row.id);
        return new TokenIssued(row.id, token, row.expiresAt, ids.size());
    }

    @Transactional(readOnly = true)
    public Detail detail(UserPrincipal actor, UUID id) {
        UUID student = owner(actor, false);
        var row =
                shares.findByIdAndStudentId(id, student)
                        .orElseThrow(CredentialSharingService::notFound);
        var ids = items(row.id);
        return new Detail(summary(row, ids.size()), views(exact(row, ids)));
    }

    public TokenIssued rotate(UserPrincipal actor, UUID id) {
        UUID student = owner(actor, true);
        var row = shares.lockedOwner(id, student).orElseThrow(CredentialSharingService::notFound);
        if (!row.status(clock.instant()).equals("ACTIVE"))
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Este enlace ya no está activo. Crea una nueva selección.");
        String token = MfaCrypto.randomToken();
        row.tokenHash = hash(token);
        event(AuditAction.CREDENTIAL_SHARE_ROTATED, id);
        return new TokenIssued(id, token, row.expiresAt, items(id).size());
    }

    public void revoke(UserPrincipal actor, UUID id) {
        UUID student = owner(actor, true);
        var row = shares.lockedOwner(id, student).orElseThrow(CredentialSharingService::notFound);
        if (row.revokedAt == null) {
            row.revokedAt = clock.instant();
            event(AuditAction.CREDENTIAL_SHARE_REVOKED, id);
        }
    }

    public SharedView view(String token) {
        var row = proof(token);
        return new SharedView(views(exact(row, items(row.id))), row.expiresAt);
    }

    public CredentialDtos.StoredDocument document(String token, UUID id) {
        var row = proof(token);
        var credential = selected(row, id);
        return new CredentialDtos.StoredDocument(
                documents.read(credential), "application/pdf", credential.getDocumentName());
    }

    public CredentialDtos.DocumentCheck check(String token, UUID id, MultipartFile file) {
        var row = proof(token);
        var credential = selected(row, id);
        return verification.checkDocument(credential.getVerificationCode(), file);
    }

    private Credential selected(CredentialShare row, UUID id) {
        if (!items(row.id).contains(id)) throw notFound();
        var rows = query.selected(row.studentId, List.of(id));
        if (rows.size() != 1) throw notFound();
        return rows.getFirst();
    }

    private List<Credential> exact(CredentialShare share, List<UUID> ids) {
        var selected = query.selected(share.studentId, ids);
        if (selected.size() != ids.size() || ids.isEmpty()) throw notFound();
        var map =
                selected.stream().collect(Collectors.toMap(Credential::getId, Function.identity()));
        return ids.stream().map(map::get).toList();
    }

    private List<UUID> items(UUID id) {
        return jdbc.queryForList(
                "select credential_id from credential_share_items where share_id=? order by position",
                UUID.class,
                id);
    }

    private CredentialShare proof(String token) {
        if (token == null || !token.matches("[A-Za-z0-9_-]{43}")) throw notFound();
        var row =
                shares.publicProof(hash(token), clock.instant())
                        .orElseThrow(CredentialSharingService::notFound);
        if (accounts.findById(row.studentId).filter(StudentAccount::isActive).isEmpty())
            throw notFound();
        return row;
    }

    private UUID owner(UserPrincipal actor, boolean lock) {
        if (actor == null
                || !actor.enabled()
                || actor.role() != UserRole.STUDENT
                || actor.tenantId() != null)
            throw new AccessDeniedException(
                    "Solo la cuenta personal del estudiante puede compartir sus credenciales.");
        var user =
                lock ? accounts.findLockedById(actor.userId()) : accounts.findById(actor.userId());
        return user.filter(StudentAccount::isActive)
                .orElseThrow(CredentialSharingService::notFound)
                .getId();
    }

    private List<SharedCredential> views(List<Credential> rows) {
        var statuses = new HashMap<UUID, String>();
        governance
                .findAllById(rows.stream().map(c -> c.getTenant().getId()).distinct().toList())
                .forEach(g -> statuses.put(g.getTenantId(), g.getStatus().name()));
        return rows.stream()
                .map(c -> {
                    var t = c.getTenant();
                    String logo =
                            t.getLogoObjectKey() == null
                                    ? null
                                    : "/api/public/institutions/"
                                            + t.getId()
                                            + "/logo?v="
                                            + Integer.toUnsignedString(
                                                    t.getLogoObjectKey().hashCode());
                    return new SharedCredential(
                            c.getId(),
                            t.getName(),
                            t.getInstitutionType().name(),
                            logo,
                            c.getHolderName(),
                            c.getCredentialType(),
                            c.getTitle(),
                            c.getStatus().name(),
                            statuses.getOrDefault(t.getId(), t.isActive() ? "ACTIVE" : "INACTIVE"),
                            c.getVerificationCode(),
                            c.getIssuedAt(),
                            c.getRevokedAt(),
                            c.getDocumentName(),
                            c.getSignedAt() != null,
                            c.isSignatureTestOnly());
                })
                .toList();
    }

    private Summary summary(CredentialShare s, int count) {
        return new Summary(
                s.id, s.label, s.status(clock.instant()), count, s.createdAt, s.expiresAt);
    }

    private void event(AuditAction action, UUID id) {
        audit.record(action, null, AuditTrail.Resource.CREDENTIAL_SHARE, id);
    }

    private static String hash(String token) {
        return MfaCrypto.hash("selected-credential-share:v1:" + token);
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "El enlace o documento no está disponible o dejó de compartirse.");
    }
}
