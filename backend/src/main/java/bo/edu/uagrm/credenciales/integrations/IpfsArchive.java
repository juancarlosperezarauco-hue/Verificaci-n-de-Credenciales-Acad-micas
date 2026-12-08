package bo.edu.uagrm.credenciales.integrations;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "credential_ipfs_archives")
public class IpfsArchive {
    @Id UUID id;

    @Column(name = "tenant_id", nullable = false)
    UUID tenantId;

    @Column(name = "document_hash", nullable = false, length = 64)
    String documentHash;

    @Column(nullable = false, length = 120)
    String cid;

    @Column(name = "created_at", nullable = false)
    Instant createdAt;

    protected IpfsArchive() {}

    IpfsArchive(UUID id, UUID tenant, String hash, String cid, Instant now) {
        this.id = id;
        tenantId = tenant;
        documentHash = hash;
        this.cid = cid;
        createdAt = now;
    }
}
