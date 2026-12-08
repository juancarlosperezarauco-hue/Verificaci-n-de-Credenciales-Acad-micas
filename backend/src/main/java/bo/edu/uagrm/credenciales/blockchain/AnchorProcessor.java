package bo.edu.uagrm.credenciales.blockchain;

import bo.edu.uagrm.credenciales.integrations.*;

import com.fasterxml.jackson.databind.ObjectMapper;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.Clock;
import java.util.*;

@Service
public class AnchorProcessor {
    private final AnchorTaskRepository tasks;
    private final IntegrationSettings settings;
    private final ObjectMapper json;
    private final Clock clock;
    private final bo.edu.uagrm.credenciales.credential.CredentialRepository credentials;

    public AnchorProcessor(
            AnchorTaskRepository tasks,
            IntegrationSettings settings,
            ObjectMapper json,
            Clock clock,
            bo.edu.uagrm.credenciales.credential.CredentialRepository credentials) {
        this.tasks = tasks;
        this.settings = settings;
        this.json = json;
        this.clock = clock;
        this.credentials = credentials;
    }

    public static String anchorId(UUID tenant, UUID credential) {
        try {
            return "0x"
                    + HexFormat.of()
                            .formatHex(
                                    MessageDigest.getInstance("SHA-256")
                                            .digest(
                                                    ("credential-anchor:v1:"
                                                                    + tenant
                                                                    + ":"
                                                                    + credential)
                                                            .getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException failure) {
            throw new IllegalStateException(failure);
        }
    }

    @Transactional
    public void processNext() {
        if (!settings.enabled("blockchain")) return;
        var selected =
                tasks.findFirstByStateAndNextAttemptAtLessThanEqualOrderByCreatedAtAsc(
                        "PENDING", clock.instant());
        if (selected.isEmpty()) return;
        var task = tasks.lock(selected.get().id).orElseThrow();
        if (!task.state.equals("PENDING") || task.nextAttemptAt.isAfter(clock.instant())) return;
        task.attempts++;
        try {
            String id = anchorId(task.tenantId, task.id);
            if (settings.get("blockchain.token").length() < 32) throw IntegrationHttp.unavailable();
            var body =
                    json.writeValueAsBytes(
                            Map.of("anchorId", id, "documentHash", "0x" + task.documentHash));
            var result =
                    json.readTree(
                            IntegrationHttp.post(
                                    settings.get("blockchain.url") + "/anchor",
                                    "application/json",
                                    settings.get("blockchain.token"),
                                    body,
                                    4096));
            String tx = result.path("transactionHash").asText(),
                    contract = result.path("contractAddress").asText(),
                    block = result.path("blockHash").asText();
            long chain = Long.parseLong(settings.get("blockchain.chain-id"));
            if (!tx.matches("0x[0-9a-fA-F]{64}")
                    || !block.matches("0x[0-9a-fA-F]{64}")
                    || !contract.matches("0x[0-9a-fA-F]{40}")
                    || !contract.equalsIgnoreCase(settings.get("blockchain.contract"))
                    || chain != result.path("chainId").asLong()
                    || result.path("blockNumber").asLong(-1) < 0
                    || !result.path("anchorId").asText().equals(id)
                    || !result.path("documentHash").asText().equals("0x" + task.documentHash))
                throw IntegrationHttp.unavailable();
            var credential =
                    credentials.findLockedByIdAndTenantId(task.id, task.tenantId).orElseThrow();
            credential.confirmBlockchain(task.documentHash, tx);
            task.state = "CONFIRMED";
            task.transactionHash = tx;
            task.chainId = chain;
            task.contractAddress = contract;
            task.blockNumber = result.path("blockNumber").asLong();
            task.blockHash = block;
            task.confirmedAt = clock.instant();
        } catch (Exception failure) {
            // No upstream error text, payload or secret is persisted or logged.
            task.state = task.attempts >= 12 ? "FAILED" : "PENDING";
            task.nextAttemptAt =
                    clock.instant().plusSeconds(Math.min(3600, 30L << Math.min(task.attempts, 7)));
        }
    }

    public record Evidence(
            String state,
            String transactionHash,
            Long chainId,
            String contractAddress,
            Long blockNumber,
            String blockHash,
            java.time.Instant confirmedAt) {}

    @Transactional(readOnly = true)
    public Evidence status(UUID tenant, UUID credential) {
        return tasks.findByIdAndTenantId(credential, tenant)
                .map(t ->
                        new Evidence(
                                t.state,
                                t.transactionHash,
                                t.chainId,
                                t.contractAddress,
                                t.blockNumber,
                                t.blockHash,
                                t.confirmedAt))
                .orElse(
                        new Evidence(
                                settings.enabled("blockchain") ? "NOT_REQUESTED" : "NOT_CONFIGURED",
                                null,
                                null,
                                null,
                                null,
                                null,
                                null));
    }
}
