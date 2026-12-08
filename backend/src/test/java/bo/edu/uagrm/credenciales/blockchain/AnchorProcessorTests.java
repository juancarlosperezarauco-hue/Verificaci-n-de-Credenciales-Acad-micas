package bo.edu.uagrm.credenciales.blockchain;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import bo.edu.uagrm.credenciales.credential.*;
import bo.edu.uagrm.credenciales.identity.StudentAccount;
import bo.edu.uagrm.credenciales.integrations.IntegrationSettings;
import bo.edu.uagrm.credenciales.tenant.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.Test;
import org.springframework.core.env.*;

import java.net.*;
import java.time.*;
import java.util.*;

class AnchorProcessorTests {
    @Test
    void requiresMatchingChainContractHashAndIdAndRetriesWithoutFalseConfirmation()
            throws Exception {
        var tenant = new Tenant("DEMO", "anchor-demo", InstitutionType.UNIVERSIDAD);
        var student =
                new StudentAccount(
                        "Estudiante DEMO",
                        "BO",
                        "CI",
                        "DEMO",
                        LocalDate.of(2000, 1, 1),
                        "La Paz",
                        "student@example.test",
                        "unused");
        var c = new Credential(tenant, student, "CERTIFICADO", "Taller DEMO");
        c.attachDocument("key", "demo.pdf", "application/pdf", "a".repeat(64));
        c.issue("CRED-DEMO", "pending:demo");
        var task = new AnchorTask(tenant.getId(), c.getId(), c.getDocumentHash(), Instant.now());
        var repo = mock(AnchorTaskRepository.class);
        when(repo.findFirstByStateAndNextAttemptAtLessThanEqualOrderByCreatedAtAsc(any(), any()))
                .thenReturn(Optional.of(task));
        when(repo.lock(task.id)).thenReturn(Optional.of(task));
        var credentials = mock(CredentialRepository.class);
        when(credentials.findLockedByIdAndTenantId(c.getId(), tenant.getId()))
                .thenReturn(Optional.of(c));
        var json = new ObjectMapper();
        var result =
                new HashMap<String, Object>(
                        Map.of(
                                "transactionHash",
                                "0x" + "1".repeat(64),
                                "chainId",
                                31337,
                                "contractAddress",
                                "0x" + "2".repeat(40),
                                "blockNumber",
                                3,
                                "blockHash",
                                "0x" + "3".repeat(64),
                                "documentHash",
                                "0x" + task.documentHash,
                                "anchorId",
                                AnchorProcessor.anchorId(task.tenantId, task.id)));
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(
                "/anchor",
                exchange -> {
                    assertEquals(
                            "x".repeat(32),
                            exchange.getRequestHeaders().getFirst("X-Service-Token"));
                    byte[] response = json.writeValueAsBytes(result);
                    exchange.sendResponseHeaders(200, response.length);
                    exchange.getResponseBody().write(response);
                    exchange.close();
                });
        server.start();
        try {
            var env = new StandardEnvironment();
            env.getPropertySources()
                    .addFirst(
                            new MapPropertySource(
                                    "test",
                                    Map.of(
                                            "app.integrations.blockchain.enabled",
                                            "true",
                                            "app.integrations.blockchain.url",
                                            "http://127.0.0.1:" + server.getAddress().getPort(),
                                            "app.integrations.blockchain.token",
                                            "x".repeat(32),
                                            "app.integrations.blockchain.chain-id",
                                            "31337",
                                            "app.integrations.blockchain.contract",
                                            "0x" + "2".repeat(40))));
            var processor =
                    new AnchorProcessor(
                            repo,
                            new IntegrationSettings(env),
                            json,
                            Clock.systemUTC(),
                            credentials);
            result.put("chainId", 137);
            processor.processNext();
            assertEquals("PENDING", task.state);
            assertNull(task.transactionHash);
            assertEquals(1, task.attempts);
            assertTrue(task.nextAttemptAt.isAfter(Instant.now()));
            task.nextAttemptAt = Instant.EPOCH;
            result.put("chainId", 31337);
            result.put("documentHash", "0x" + "b".repeat(64));
            processor.processNext();
            assertEquals("PENDING", task.state);
            task.nextAttemptAt = Instant.EPOCH;
            result.put("documentHash", "0x" + task.documentHash);
            processor.processNext();
            assertEquals("CONFIRMED", task.state);
            assertEquals(result.get("transactionHash"), c.getBlockchainTxId());
            assertNotNull(task.confirmedAt);
            processor.processNext();
            assertEquals(3, task.attempts);
            assertNotEquals(
                    AnchorProcessor.anchorId(task.tenantId, task.id),
                    AnchorProcessor.anchorId(UUID.randomUUID(), task.id));
        } finally {
            server.stop(0);
        }
    }
}
