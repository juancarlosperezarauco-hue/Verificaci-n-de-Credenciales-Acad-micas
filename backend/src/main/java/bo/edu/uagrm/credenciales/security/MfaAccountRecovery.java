package bo.edu.uagrm.credenciales.security;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name="mfa_account_recovery_requests")
class MfaAccountRecovery {
    enum Status { PENDING_REVIEW, APPROVED, REJECTED, COMPLETED, CANCELLED, EXPIRED }
    enum Reason { DEVICE_LOST, BACKUP_CODES_LOST, BOTH_LOST }
    @Id UUID id;
    @Column(name="user_id",nullable=false) UUID userId;
    @Column(name="tenant_id") UUID tenantId;
    @Column(nullable=false) UUID generation;
    @Column(name="token_hash",nullable=false,length=64) String tokenHash;
    @Enumerated(EnumType.STRING) @Column(nullable=false,length=24) Status status;
    @Enumerated(EnumType.STRING) @Column(nullable=false,length=24) Reason reason;
    @Column(name="created_at",nullable=false) Instant createdAt;
    @Column(name="expires_at",nullable=false) Instant expiresAt;
    @Column(name="completed_at") Instant completedAt;
    @Column(name="pending_secret_hash",length=64) String pendingSecretHash;
    @Column(nullable=false) int attempts;
    @Version long version;
    boolean open(){return status==Status.PENDING_REVIEW||status==Status.APPROVED;}
}
