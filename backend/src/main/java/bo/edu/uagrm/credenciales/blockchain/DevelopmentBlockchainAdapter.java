package bo.edu.uagrm.credenciales.blockchain;

import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
        name = "app.integrations.blockchain.enabled",
        havingValue = "false",
        matchIfMissing = true)
public class DevelopmentBlockchainAdapter implements BlockchainAnchorPort {
    @Override
    public String anchor(UUID tenantId, UUID credentialId, String documentHash) {
        return "pending:" + credentialId;
    }
}
