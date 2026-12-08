package bo.edu.uagrm.credenciales.integrations;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import bo.edu.uagrm.credenciales.TestPdfs;
import bo.edu.uagrm.credenciales.audit.AuditTrail;
import bo.edu.uagrm.credenciales.credential.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.core.env.*;

import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

class IpfsArchiveTests {
    @Test
    void encryptsBeforeUploadRecoversIdenticalPdfAndRejectsTamperedCiphertext() throws Exception {
        var cipher = new AtomicReference<byte[]>();
        var hold = new AtomicBoolean(false);
        var arrived = new CountDownLatch(2);
        var release = new CountDownLatch(1);
        var requests = Executors.newVirtualThreadPerTaskExecutor();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(requests);
        server.createContext(
                "/api/v0/add",
                exchange -> {
                    String body =
                            new String(
                                    exchange.getRequestBody().readAllBytes(),
                                    StandardCharsets.UTF_8);
                    cipher.set(
                            body.substring(body.indexOf("\r\n\r\n") + 4, body.lastIndexOf("\r\n--"))
                                    .getBytes(StandardCharsets.UTF_8));
                    byte[] response =
                            ("{\"Hash\":\"b" + "a".repeat(58) + "\"}")
                                    .getBytes(StandardCharsets.UTF_8);
                    exchange.sendResponseHeaders(200, response.length);
                    exchange.getResponseBody().write(response);
                    exchange.close();
                });
        server.createContext(
                "/api/v0/cat",
                exchange -> {
                    if (hold.get()) {
                        arrived.countDown();
                        try {
                            if (!release.await(10, TimeUnit.SECONDS))
                                throw new java.io.IOException("Test timed out");
                        } catch (InterruptedException interrupted) {
                            Thread.currentThread().interrupt();
                            throw new java.io.IOException(interrupted);
                        }
                    }
                    exchange.sendResponseHeaders(200, cipher.get().length);
                    exchange.getResponseBody().write(cipher.get());
                    exchange.close();
                });
        server.start();
        try {
            var fixture = exercise("http://127.0.0.1:" + server.getAddress().getPort());
            assertFalse(new String(cipher.get(), StandardCharsets.UTF_8).contains("DEMO"));
            hold.set(true);
            try (var clients = Executors.newFixedThreadPool(2)) {
                var first = clients.submit(() -> fixture.service.read(fixture.credential));
                var second = clients.submit(() -> fixture.service.read(fixture.credential));
                try {
                    assertTrue(arrived.await(8, TimeUnit.SECONDS));
                    var busy =
                            assertThrows(
                                    org.springframework.web.server.ResponseStatusException.class,
                                    () -> fixture.service.read(fixture.credential));
                    assertEquals(429, busy.getStatusCode().value());
                } finally {
                    release.countDown();
                }
                assertArrayEquals(
                        first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS));
            }
            hold.set(false);
            cipher.get()[cipher.get().length - 5] ^= 1;
            assertThrows(
                    IllegalStateException.class, () -> fixture.service.read(fixture.credential));
        } finally {
            release.countDown();
            server.stop(0);
            requests.shutdownNow();
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "KUBO_TEST_URL", matches = "http://127.0.0.1:[0-9]+")
    void realKuboAddAndCatRoundTripAnEncryptedPdf() throws Exception {
        exercise(System.getenv("KUBO_TEST_URL"));
    }

    record Fixture(IpfsArchiveService service, Credential credential) {}

    Fixture exercise(String url) throws Exception {
        var env = new StandardEnvironment();
        env.getPropertySources()
                .addFirst(
                        new MapPropertySource(
                                "test",
                                Map.of(
                                        "app.integrations.ipfs.enabled",
                                        "true",
                                        "app.integrations.ipfs.url",
                                        url,
                                        "app.integrations.ipfs.encryption-key",
                                        Base64.getEncoder().encodeToString(new byte[32]))));
        var repo = mock(IpfsArchiveRepository.class);
        Map<UUID, IpfsArchive> rows = new HashMap<>();
        when(repo.findByIdAndTenantId(any(), any()))
                .thenAnswer(i ->
                        Optional.ofNullable(rows.get(i.getArgument(0)))
                                .filter(a -> a.tenantId.equals(i.getArgument(1))));
        when(repo.save(any()))
                .thenAnswer(i -> {
                    IpfsArchive row = i.getArgument(0);
                    rows.put(row.id, row);
                    return row;
                });
        var documents = mock(CredentialDocumentService.class);
        byte[] pdf = TestPdfs.create("Certificado DEMO");
        when(documents.readValidated(any())).thenReturn(pdf);
        when(documents.matches(any(), any())).thenAnswer(i -> Arrays.equals(pdf, i.getArgument(1)));
        var c = PortableCredentialTests.credential();
        c.attachDocument(
                "object",
                "certificado.pdf",
                "application/pdf",
                HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(pdf)));
        var service =
                new IpfsArchiveService(
                        repo,
                        documents,
                        new IntegrationSettings(env),
                        new ObjectMapper(),
                        Clock.systemUTC(),
                        mock(AuditTrail.class));
        assertThrows(IllegalArgumentException.class, () -> service.archive(c));
        c.issue("CRED-DEMO", "pending:demo");
        assertTrue(service.archive(c).archived());
        assertTrue(service.archive(c).archived());
        verify(repo, times(1)).save(any());
        assertArrayEquals(pdf, service.read(c));
        assertFalse(service.status(UUID.randomUUID(), c.getId()).archived());
        return new Fixture(service, c);
    }
}
