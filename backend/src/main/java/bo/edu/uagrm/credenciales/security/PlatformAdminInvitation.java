package bo.edu.uagrm.credenciales.security;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "platform_admin_invitations")
class PlatformAdminInvitation {
    @Id UUID id;

    @Column(name = "user_id", nullable = false, unique = true)
    UUID userId;

    @Column(name = "creator_id", nullable = false)
    UUID creatorId;

    @Column(name = "token_hash", nullable = false, length = 64, unique = true)
    String tokenHash;

    @Column(name = "identity_confirmed", nullable = false)
    boolean identityConfirmed;

    @Column(name = "created_at", nullable = false)
    Instant createdAt;

    @Column(name = "expires_at", nullable = false)
    Instant expiresAt;

    @Column(name = "accepted_at")
    Instant acceptedAt;

    @Column(name = "revoked_at")
    Instant revokedAt;

    @Column(name = "pending_secret_hash", length = 64)
    String pendingSecretHash;

    @Column(nullable = false)
    int attempts;

    @Version long version;

    String status(Instant now) {
        return acceptedAt != null
                ? "ACCEPTED"
                : revokedAt != null ? "REVOKED" : !expiresAt.isAfter(now) ? "EXPIRED" : "PENDING";
    }

    boolean available(Instant now) {
        return status(now).equals("PENDING") && attempts < 5;
    }
}
