package bo.edu.uagrm.credenciales.template;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class CertificateAssistantClientTests {
  private final ObjectMapper json = new ObjectMapper();

  @Test
  void sendsTheStructuredRequestToAnHttp11OnlyServiceWithoutAnH2cUpgrade() throws Exception {
    var received = new AtomicReference<byte[]>();
    var contentType = new AtomicReference<String>();
    var serviceToken = new AtomicReference<String>();
    var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/certificates/status",
        exchange -> {
          boolean upgrade = exchange.getRequestHeaders().getFirst("Upgrade") != null;
          byte[] body = (upgrade ? "{}" : "{\"configured\":true}").getBytes(StandardCharsets.UTF_8);
          exchange.getResponseHeaders().set("Content-Type", "application/json");
          exchange.sendResponseHeaders(upgrade ? 422 : 200, body.length);
          exchange.getResponseBody().write(body);
          exchange.close();
        });
    server.createContext(
        "/certificates/suggest",
        exchange -> {
          // Uvicorn's HTTP/1.1 service cannot accept a cleartext HTTP/2 upgrade.
          if (exchange.getRequestHeaders().getFirst("Upgrade") != null) {
            byte[] error =
                "{\"detail\":\"HTTP/1.1 request required\"}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(422, error.length);
            exchange.getResponseBody().write(error);
            exchange.close();
            return;
          }
          received.set(exchange.getRequestBody().readAllBytes());
          contentType.set(exchange.getRequestHeaders().getFirst("Content-Type"));
          serviceToken.set(exchange.getRequestHeaders().getFirst("X-Service-Token"));
          byte[] body =
              json.writeValueAsBytes(
                  Map.of(
                      "name",
                      "Modelo ficticio",
                      "heading",
                      "Certificado de participación",
                      "bodyText",
                      "Por participar en {{programName}}.",
                      "orientation",
                      "LANDSCAPE",
                      "font",
                      "SERIF"));
          exchange.getResponseHeaders().set("Content-Type", "application/json");
          exchange.sendResponseHeaders(200, body.length);
          exchange.getResponseBody().write(body);
          exchange.close();
        });
    server.start();
    try {
      var client =
          new CertificateAssistantClient(
              "http://127.0.0.1:" + server.getAddress().getPort(),
              "fictional-service-token-for-http-tests",
              true);
      var request =
          Map.<String, Object>of(
              "institution",
              Map.of(
                  "name",
                  "Institución ficticia",
                  "kind",
                  "INSTITUTO",
                  "primaryColor",
                  "#1D4ED8",
                  "secondaryColor",
                  "#0F766E",
                  "accentColor",
                  "#D97706"),
              "credentialType",
              "CERTIFICADO",
              "instructions",
              "Diseño formal de demostración",
              "operation",
              "NEW",
              "sourceFormat",
              "NONE");
      assertTrue(client.availability().configured());
      var proposal = client.suggest(request);
      assertEquals("Modelo ficticio", proposal.name());
      assertEquals("SERIF", proposal.font());
      assertEquals(json.valueToTree(request), json.readTree(received.get()));
      assertTrue(contentType.get().startsWith("application/json"));
      assertEquals("fictional-service-token-for-http-tests", serviceToken.get());
    } finally {
      server.stop(0);
    }
  }
}
