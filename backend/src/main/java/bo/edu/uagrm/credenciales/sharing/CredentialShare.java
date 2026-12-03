package bo.edu.uagrm.credenciales.sharing;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "credential_shares")
class CredentialShare {
    @Id UUID id;

    @Column(name = "student_id", nullable = false)
    UUID studentId;

    @Column(nullable = false, length = 140)
    String label;

    @Column(name = "token_hash", nullable = false, unique = true, length = 64)
    String tokenHash;

    @Column(name = "created_at", nullable = false)
    Instant createdAt;

    @Column(name = "expires_at")
    Instant expiresAt;

    @Column(name = "revoked_at")
    Instant revokedAt;

    @Version long version;

    String status(Instant now) {
        return revokedAt != null
                ? "REVOKED"
                : expiresAt != null && !expiresAt.isAfter(now) ? "EXPIRED" : "ACTIVE";
    }
}
