package bo.edu.uagrm.credenciales.integrations;

import static org.junit.jupiter.api.Assertions.*;

import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.Test;

import java.net.*;
import java.time.*;
import java.util.concurrent.*;

class IntegrationHttpTests {
    @Test
    void responseBudgetRedirectRejectionAndDeadlineIncludeTheBody() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var threads = Executors.newVirtualThreadPerTaskExecutor();
        server.setExecutor(threads);
        var headersSent = new CountDownLatch(1);
        var finish = new CountDownLatch(1);
        server.createContext(
                "/large",
                e -> {
                    e.sendResponseHeaders(200, 0);
                    try (var out = e.getResponseBody()) {
                        out.write(new byte[4096]);
                    }
                });
        server.createContext(
                "/redirect",
                e -> {
                    e.getResponseHeaders().add("Location", "/large");
                    e.sendResponseHeaders(302, -1);
                    e.close();
                });
        server.createContext(
                "/slow",
                e -> {
                    e.sendResponseHeaders(200, 100);
                    e.getResponseBody().write(1);
                    e.getResponseBody().flush();
                    headersSent.countDown();
                    try {
                        finish.await(5, TimeUnit.SECONDS);
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                    }
                    e.close();
                });
        server.start();
        String root = "http://127.0.0.1:" + server.getAddress().getPort();
        try {
            assertThrows(
                    org.springframework.web.server.ResponseStatusException.class,
                    () ->
                            IntegrationHttp.post(
                                    root + "/large", "application/json", null, new byte[0], 16));
            assertThrows(
                    org.springframework.web.server.ResponseStatusException.class,
                    () ->
                            IntegrationHttp.post(
                                    root + "/redirect",
                                    "application/json",
                                    null,
                                    new byte[0],
                                    4096));
            long start = System.nanoTime();
            assertThrows(
                    org.springframework.web.server.ResponseStatusException.class,
                    () ->
                            IntegrationHttp.post(
                                    root + "/slow",
                                    "application/json",
                                    null,
                                    new byte[0],
                                    4096,
                                    Duration.ofMillis(500)));
            assertTrue(headersSent.await(1, TimeUnit.SECONDS));
            assertTrue(Duration.ofNanos(System.nanoTime() - start).toMillis() < 2500);
        } finally {
            finish.countDown();
            server.stop(0);
            threads.shutdownNow();
        }
    }
}
