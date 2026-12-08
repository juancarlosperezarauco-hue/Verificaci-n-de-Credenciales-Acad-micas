package bo.edu.uagrm.credenciales.blockchain;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "blockchain_anchor_tasks")
public class AnchorTask {
    @Id UUID id;

    @Column(name = "tenant_id", nullable = false)
    UUID tenantId;

    @Column(name = "document_hash", nullable = false, length = 64)
    String documentHash;

    @Column(nullable = false, length = 16)
    String state;

    @Column(nullable = false)
    int attempts;

    @Column(name = "next_attempt_at", nullable = false)
    Instant nextAttemptAt;

    @Column(name = "created_at", nullable = false)
    Instant createdAt;

    @Column(name = "transaction_hash", length = 66)
    String transactionHash;

    @Column(name = "chain_id")
    Long chainId;

    @Column(name = "contract_address", length = 42)
    String contractAddress;

    @Column(name = "block_number")
    Long blockNumber;

    @Column(name = "block_hash", length = 66)
    String blockHash;

    @Column(name = "confirmed_at")
    Instant confirmedAt;

    @Version long version;

    protected AnchorTask() {}

    AnchorTask(UUID tenant, UUID credential, String hash, Instant now) {
        id = credential;
        tenantId = tenant;
        documentHash = hash;
        state = "PENDING";
        createdAt = now;
        nextAttemptAt = now;
    }
}
