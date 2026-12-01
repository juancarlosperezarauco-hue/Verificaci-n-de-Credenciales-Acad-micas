package bo.edu.uagrm.credenciales.security;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name="mfa_account_recovery_reviews")
class MfaAccountRecoveryReview {
    enum Decision { APPROVE, REJECT }
    enum Method { IN_PERSON, INSTITUTIONAL_CONTACT }
    @Id UUID id;
    @Column(name="request_id",nullable=false) UUID requestId;
    @Column(name="target_user_id",nullable=false) UUID targetUserId;
    @Column(name="reviewer_id",nullable=false) UUID reviewerId;
    @Column(name="reviewer_generation",nullable=false) UUID reviewerGeneration;
    @Enumerated(EnumType.STRING) @Column(nullable=false,length=12) Decision decision;
    @Enumerated(EnumType.STRING) @Column(length=30) Method method;
    @Column(name="identity_confirmed",nullable=false) boolean identityConfirmed;
    @Column(name="created_at",nullable=false) Instant createdAt;
}
