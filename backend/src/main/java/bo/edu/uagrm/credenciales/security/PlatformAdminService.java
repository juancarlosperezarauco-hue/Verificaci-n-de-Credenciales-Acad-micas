package bo.edu.uagrm.credenciales.security;

import static bo.edu.uagrm.credenciales.audit.AuditAction.*;

import bo.edu.uagrm.credenciales.audit.*;
import bo.edu.uagrm.credenciales.user.*;

import org.springframework.data.domain.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.*;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@Transactional
public class PlatformAdminService {
    private final PlatformAccessControlRepository control;
    private final PlatformAdminInvitationRepository invitations;
    private final AppUserRepository users;
    private final UserMfaRepository factors;
    private final PasswordEncoder passwords;
    private final MfaCrypto crypto;
    private final MfaTotp totp;
    private final MfaService mfa;
    private final SessionRegistry sessions;
    private final AuditTrail audit;
    private final Clock clock;

    public PlatformAdminService(
            PlatformAccessControlRepository control,
            PlatformAdminInvitationRepository invitations,
            AppUserRepository users,
            UserMfaRepository factors,
            PasswordEncoder passwords,
            MfaCrypto crypto,
            MfaTotp totp,
            MfaService mfa,
            SessionRegistry sessions,
            AuditTrail audit,
            Clock clock) {
        this.control = control;
        this.invitations = invitations;
        this.users = users;
        this.factors = factors;
        this.passwords = passwords;
        this.crypto = crypto;
        this.totp = totp;
        this.mfa = mfa;
        this.sessions = sessions;
        this.audit = audit;
        this.clock = clock;
    }

    public record Ticket(UUID id, String activationToken, String email, Instant expiresAt) {
        @Override
        public String toString() {
            return "PlatformInvitationTicket[redacted]";
        }
    }

    public record Inspection(String name, String email, String status, Instant expiresAt) {}

    public record Administrator(
            UUID id,
            String name,
            String email,
            boolean active,
            boolean mfaEnabled,
            boolean current,
            String invitationStatus,
            UUID invitationId,
            Instant invitationExpiresAt) {}

    public record Directory(
            List<Administrator> content,
            int number,
            int size,
            long totalElements,
            int totalPages,
            long eligibleReviewers,
            boolean recoveryReady,
            boolean canManage) {}

    @Transactional(readOnly = true)
    public Directory list(UserPrincipal actor, int page, int size) {
        requireRoot(actor);
        if (page < 0 || page > 10000 || size < 1 || size > 50)
            throw new IllegalArgumentException("Paginación inválida.");
        var result =
                users.findByTenantIsNullAndRole(
                        UserRole.SUPER_ADMIN, PageRequest.of(page, size, Sort.by("email", "id")));
        var ids = result.map(AppUser::getId).getContent();
        var configs =
                ids.isEmpty()
                        ? Map.<UUID, UserMfa>of()
                        : factors.findAllById(ids).stream()
                                .collect(Collectors.toMap(f -> f.userId, Function.identity()));
        var invited =
                ids.isEmpty()
                        ? Map.<UUID, PlatformAdminInvitation>of()
                        : invitations.findByUserIdIn(ids).stream()
                                .collect(Collectors.toMap(i -> i.userId, Function.identity()));
        var rows =
                result.stream()
                        .map(u -> {
                            var config = configs.get(u.getId());
                            var invite = invited.get(u.getId());
                            return new Administrator(
                                    u.getId(),
                                    u.getFullName(),
                                    u.getEmail(),
                                    u.isActive(),
                                    config != null && config.enabled,
                                    u.getId().equals(actor.userId()),
                                    invite == null ? null : invite.status(clock.instant()),
                                    invite == null ? null : invite.id,
                                    invite == null ? null : invite.expiresAt);
                        })
                        .toList();
        long ready = eligibleReviewers();
        return new Directory(
                rows,
                page,
                size,
                result.getTotalElements(),
                result.getTotalPages(),
                ready,
                ready >= 3,
                actor.mfaVerified()
                        && factors.findById(actor.userId()).map(c -> c.enabled).orElse(false));
    }

    @Transactional(readOnly = true)
    public long eligibleReviewers() {
        return factors.activePlatformReviewers();
    }

    public Ticket invite(
            UserPrincipal actor,
            String name,
            String email,
            boolean identityConfirmed,
            String password,
            String code) {
        lockGlobal();
        strongAuthentication(actor, password, code);
        if (!identityConfirmed)
            throw new IllegalArgumentException(
                    "Comprueba la identidad del destinatario antes de invitarlo.");
        String normalized = email.strip().toLowerCase(Locale.ROOT), fullName = name.strip();
        if (fullName.length() < 3)
            throw new IllegalArgumentException("Escribe el nombre completo del destinatario.");
        var user = users.findByTenantIsNullAndEmail(normalized).orElse(null);
        PlatformAdminInvitation invite;
        if (user == null) {
            user =
                    new AppUser(
                            null,
                            normalized,
                            passwords.encode(MfaCrypto.randomToken()),
                            UserRole.SUPER_ADMIN);
            user.setFullName(fullName);
            user.disable();
            users.saveAndFlush(user);
            var config = new UserMfa();
            config.userId = user.getId();
            factors.saveAndFlush(config);
            invite = new PlatformAdminInvitation();
            invite.id = UUID.randomUUID();
            invite.userId = user.getId();
        } else {
            if (!root(user) || user.isActive()) throw conflict("Esta cuenta global ya existe.");
            var config = factors.locked(user.getId()).orElse(null);
            invite =
                    invitations
                            .findByUserId(user.getId())
                            .orElseThrow(() ->
                                    conflict("No se puede reemplazar el acceso de esta cuenta."));
            if (invite.acceptedAt != null || config == null || config.enabled)
                throw conflict("Esta cuenta requiere su procedimiento de recuperación.");
            clearPending(config);
            user.changePasswordHash(passwords.encode(MfaCrypto.randomToken()));
            user.setFullName(fullName);
        }
        String token = MfaCrypto.randomToken();
        invite.creatorId = actor.userId();
        invite.tokenHash = hash(invite.id, token);
        invite.createdAt = clock.instant();
        invite.expiresAt = invite.createdAt.plus(Duration.ofHours(24));
        invite.identityConfirmed = true;
        invite.revokedAt = null;
        invite.pendingSecretHash = null;
        invite.attempts = 0;
        invitations.saveAndFlush(invite);
        event(PLATFORM_ADMIN_INVITED, user.getId());
        return new Ticket(invite.id, token, normalized, invite.expiresAt);
    }

    public void revoke(UserPrincipal actor, UUID id, String password, String code) {
        lockGlobal();
        strongAuthentication(actor, password, code);
        UUID owner = invitations.owner(id).orElseThrow(() -> conflict("Invitación no disponible."));
        var config = factors.locked(owner).orElseThrow();
        var invite = invitations.locked(id).orElseThrow();
        if (invite.acceptedAt != null)
            throw conflict("La cuenta ya está activada. Utiliza su estado de acceso.");
        invite.revokedAt = clock.instant();
        invite.pendingSecretHash = null;
        clearPending(config);
        event(PLATFORM_ADMIN_INVITE_REVOKED, owner);
    }

    public void setActive(
            UserPrincipal actor, UUID id, boolean active, String password, String code) {
        lockGlobal();
        strongAuthentication(actor, password, code);
        if (actor.userId().equals(id))
            throw new AccessDeniedException("No puedes cambiar tu propio estado de acceso.");
        // Same order as public activation: factor, then invitation, then account.
        factors.locked(id);
        var invite = invitations.findByUserId(id).orElse(null);
        var user =
                users.findByIdAndTenantIsNull(id)
                        .filter(PlatformAdminService::root)
                        .orElseThrow(() -> conflict("Cuenta global no disponible."));
        if (invite != null && invite.acceptedAt == null)
            throw conflict("La persona debe completar su invitación y MFA.");
        if (user.isActive() == active) return;
        if (active) user.enable();
        else {
            if (users.countByTenantIsNullAndRoleAndActiveTrue(UserRole.SUPER_ADMIN) <= 1)
                throw conflict("Conserva al menos otra cuenta global activa.");
            user.disable();
            sessions.revokeUser(id);
        }
        event(active ? PLATFORM_ADMIN_ENABLED : PLATFORM_ADMIN_DISABLED, id);
    }

    public Optional<Inspection> inspect(UUID id, String token) {
        var pair = locked(id, token);
        if (pair == null) return Optional.empty();
        var user = users.findById(pair.invite.userId).orElse(null);
        if (!root(user)) return Optional.empty();
        return Optional.of(
                new Inspection(
                        user.getFullName(),
                        user.getEmail(),
                        pair.invite.status(clock.instant()),
                        pair.invite.expiresAt));
    }

    public Optional<MfaService.Setup> setup(UUID id, String token, String password) {
        var pair = locked(id, token);
        if (pair == null || !pair.invite.available(clock.instant())) return Optional.empty();
        var user = users.findById(pair.invite.userId).orElse(null);
        if (!root(user) || user.isActive() || pair.config.enabled) return Optional.empty();
        user.changePasswordHash(passwords.encode(password));
        var result = mfa.prepare(UserPrincipal.from(user), pair.config);
        pair.config.pendingUntil =
                result.expiresAt().isBefore(pair.invite.expiresAt)
                        ? result.expiresAt()
                        : pair.invite.expiresAt;
        pair.invite.pendingSecretHash = seedHash(id, result.secret());
        return Optional.of(
                new MfaService.Setup(
                        result.secret(), result.otpauthUri(), pair.config.pendingUntil));
    }

    /** Failures return before the controller throws so attempts are committed. */
    public Optional<MfaService.Enabled> confirm(
            UUID id, String token, String password, String code) {
        var pair = locked(id, token);
        if (pair == null || !pair.invite.available(clock.instant())) return Optional.empty();
        var invite = pair.invite;
        var config = pair.config;
        var user = users.findById(invite.userId).orElse(null);
        if (!root(user) || user.isActive() || config.enabled) return Optional.empty();
        String secret =
                config.pendingSecret == null
                        ? null
                        : crypto.decrypt(user.getId(), config.pendingSecret);
        boolean prepared =
                secret != null
                        && config.pendingUntil != null
                        && config.pendingUntil.isAfter(clock.instant())
                        && seedHash(id, secret).equals(invite.pendingSecretHash);
        if (!prepared
                || !passwords.matches(password, user.getPasswordHash())
                || totp.match(secret, code, -1) < 0) {
            invite.attempts++;
            if (invite.attempts >= 5) {
                invite.revokedAt = clock.instant();
                invite.pendingSecretHash = null;
                clearPending(config);
                event(PLATFORM_ADMIN_INVITE_REVOKED, invite.userId);
            }
            return Optional.empty();
        }
        user.enable();
        var enabled = mfa.confirm(UserPrincipal.from(user), code);
        invite.acceptedAt = clock.instant();
        invite.pendingSecretHash = null;
        event(PLATFORM_ADMIN_ACTIVATED, user.getId());
        return Optional.of(enabled);
    }

    private record Locked(PlatformAdminInvitation invite, UserMfa config) {}

    private Locked locked(UUID id, String token) {
        String digest = hash(id, token);
        UUID owner = invitations.owner(id, digest).orElse(null);
        if (owner == null) return null;
        var config = factors.locked(owner).orElse(null);
        if (config == null) return null;
        var invite = invitations.locked(id).orElse(null);
        return invite != null && invite.tokenHash.equals(digest)
                ? new Locked(invite, config)
                : null;
    }

    private void lockGlobal() {
        control.locked()
                .orElseThrow(() ->
                        new IllegalStateException(
                                "Falta el control de acceso global. Aplica las migraciones."));
    }

    private void strongAuthentication(UserPrincipal actor, String password, String code) {
        requireRoot(actor);
        var user =
                users.findByIdAndTenantIsNull(actor.userId())
                        .filter(u -> root(u) && u.isActive())
                        .orElseThrow(
                                () -> new AccessDeniedException("Cuenta global no disponible."));
        var config = factors.locked(actor.userId()).orElse(null);
        if (!actor.mfaVerified() || config == null || !config.enabled)
            throw new AccessDeniedException(
                    "Activa MFA e ingresa con el segundo factor para administrar cuentas globales.");
        if (!passwords.matches(password, user.getPasswordHash()))
            throw new BadCredentialsException("Contraseña actual incorrecta.");
        long counter =
                totp.match(
                        crypto.decrypt(actor.userId(), config.encryptedSecret),
                        code,
                        config.lastCounter);
        if (counter < 0)
            throw new BadCredentialsException("Utiliza un código TOTP nuevo de tu autenticador.");
        config.lastCounter = counter;
    }

    private static void requireRoot(UserPrincipal p) {
        if (p == null || !p.enabled() || p.role() != UserRole.SUPER_ADMIN || p.tenantId() != null)
            throw new AccessDeniedException("Solo superadministración global.");
    }

    private static boolean root(AppUser u) {
        return u != null && u.getTenant() == null && u.getRole() == UserRole.SUPER_ADMIN;
    }

    private void clearPending(UserMfa config) {
        config.pendingSecret = null;
        config.pendingUntil = null;
        config.pendingRecoveryId = null;
    }

    private void event(AuditAction action, UUID user) {
        audit.record(action, null, AuditTrail.Resource.PLATFORM_ACCESS, user);
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }

    private static String hash(UUID id, String token) {
        return MfaCrypto.hash("platform-admin-invitation:" + id + ":" + token.strip());
    }

    private static String seedHash(UUID id, String secret) {
        return MfaCrypto.hash("platform-admin-preparation:" + id + ":" + secret);
    }
}
