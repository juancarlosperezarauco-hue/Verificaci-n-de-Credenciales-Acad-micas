package bo.edu.uagrm.credenciales.blockchain;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.*;

import java.time.Clock;
import java.util.UUID;

@Component
@ConditionalOnProperty(name = "app.integrations.blockchain.enabled", havingValue = "true")
public class QueuedBlockchainAdapter implements BlockchainAnchorPort {
    private final AnchorTaskRepository tasks;
    private final Clock clock;

    public QueuedBlockchainAdapter(AnchorTaskRepository tasks, Clock clock) {
        this.tasks = tasks;
        this.clock = clock;
    }

    // An outbox insert must commit or roll back together with issuance. Never an RPC inside
    // issuance.
    @Transactional(propagation = Propagation.MANDATORY)
    public String anchor(UUID tenant, UUID credential, String hash) {
        if (hash == null || !hash.matches("[a-f0-9]{64}"))
            throw new IllegalArgumentException("Hash inválido.");
        var existing = tasks.findById(credential);
        if (existing.isPresent()) {
            var task = existing.get();
            if (!task.tenantId.equals(tenant) || !task.documentHash.equals(hash))
                throw new IllegalStateException("Anclaje incompatible.");
            if (task.state.equals("FAILED")) {
                task.state = "PENDING";
                task.attempts = 0;
                task.nextAttemptAt = clock.instant();
            }
            return task.transactionHash == null ? "pending:" + credential : task.transactionHash;
        }
        tasks.save(new AnchorTask(tenant, credential, hash, clock.instant()));
        return "pending:" + credential;
    }
}
