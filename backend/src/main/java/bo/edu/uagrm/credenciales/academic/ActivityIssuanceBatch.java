package bo.edu.uagrm.credenciales.academic;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "activity_issuance_batches")
class ActivityIssuanceBatch {
    @Id UUID id;

    @Column(name = "tenant_id", nullable = false)
    UUID tenantId;

    @Column(name = "program_id", nullable = false)
    UUID programId;

    @Column(name = "operation_key", nullable = false)
    UUID operationKey;

    @Column(name = "payload_hash", nullable = false, length = 64)
    String payloadHash;

    @Column(name = "created_by", nullable = false)
    UUID createdBy;

    @Column(name = "credential_type", nullable = false, length = 60)
    String credentialType;

    @Column(name = "document_title", nullable = false, length = 220)
    String documentTitle;

    @Column(name = "template_version_id")
    UUID templateVersionId;

    @Column(name = "common_fields", nullable = false, columnDefinition = "text")
    String commonFields = "[]";

    @Enumerated(EnumType.STRING)
    @Column(name = "delivery_mode", nullable = false, length = 20)
    bo.edu.uagrm.credenciales.credential.CredentialDeliveryMode deliveryMode =
            bo.edu.uagrm.credenciales.credential.CredentialDeliveryMode.GENERATED;

    @Column(name = "created_at", nullable = false)
    Instant createdAt;

    protected ActivityIssuanceBatch() {}
}
