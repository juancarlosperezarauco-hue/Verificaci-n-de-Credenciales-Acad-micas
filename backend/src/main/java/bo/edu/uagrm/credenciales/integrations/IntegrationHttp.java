package bo.edu.uagrm.credenciales.integrations;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;

/**
 * Fixed operator-configured destinations only. Never follows redirects or exposes upstream errors.
 */
public final class IntegrationHttp {
    private static final HttpClient CLIENT =
            HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(3))
                    .followRedirects(HttpClient.Redirect.NEVER)
                    .build();

    private IntegrationHttp() {}

    public static byte[] post(
            String url, String contentType, String token, byte[] body, int maxBytes) {
        try {
            URI uri = URI.create(url);
            if (uri.getHost() == null
                    || uri.getUserInfo() != null
                    || !(uri.getScheme().equals("http") || uri.getScheme().equals("https")))
                throw new IllegalArgumentException();
            var builder =
                    HttpRequest.newBuilder(uri)
                            .timeout(Duration.ofSeconds(35))
                            .header("Content-Type", contentType);
            if (token != null && !token.isBlank()) builder.header("X-Service-Token", token);
            var response =
                    CLIENT.send(
                            builder.POST(HttpRequest.BodyPublishers.ofByteArray(body)).build(),
                            HttpResponse.BodyHandlers.ofInputStream());
            try (var stream = response.body()) {
                if (response.statusCode() != 200) throw unavailable();
                byte[] value = stream.readNBytes(maxBytes + 1);
                if (value.length > maxBytes) throw unavailable();
                return value;
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw unavailable();
        } catch (IOException | IllegalArgumentException failure) {
            throw unavailable();
        }
    }

    public static ResponseStatusException unavailable() {
        return new ResponseStatusException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "La integración no está disponible o no está configurada.");
    }
}
