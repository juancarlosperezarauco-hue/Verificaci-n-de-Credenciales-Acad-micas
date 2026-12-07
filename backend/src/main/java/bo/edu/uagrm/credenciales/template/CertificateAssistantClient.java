package bo.edu.uagrm.credenciales.template;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Semaphore;

@Service
public class CertificateAssistantClient {
    public record Availability(boolean configured) {}

    public record Plan(
            String name, String heading, String bodyText, String orientation, String font) {}

    private final RestClient http;
    private final boolean enabled;
    private final Semaphore worker = new Semaphore(1);

    public CertificateAssistantClient(
            @Value("${app.ai.url:http://ai-service:8000}") String url,
            @Value("${app.ai.token:}") String token,
            @Value("${app.ai.enabled:false}") boolean enabled) {
        var uri = URI.create(url);
        if (!Set.of("http", "https").contains(uri.getScheme())
                || uri.getHost() == null
                || uri.getUserInfo() != null)
            throw new IllegalArgumentException("URL del servicio de IA inválida.");
        this.enabled = enabled && token.length() >= 32;
        var factory =
                new JdkClientHttpRequestFactory(
                        HttpClient.newBuilder()
                                // The private Uvicorn service accepts HTTP/1.1, not h2c upgrades.
                                .version(HttpClient.Version.HTTP_1_1)
                                .connectTimeout(Duration.ofSeconds(3))
                                .followRedirects(HttpClient.Redirect.NEVER)
                                .build());
        factory.setReadTimeout(Duration.ofSeconds(30));
        http =
                RestClient.builder()
                        .baseUrl(url)
                        .requestFactory(factory)
                        .defaultHeader("X-Service-Token", token)
                        .build();
    }

    public Availability availability() {
        if (!enabled) return new Availability(false);
        try {
            var result = http.get().uri("/certificates/status").retrieve().body(Availability.class);
            return result == null ? new Availability(false) : result;
        } catch (RestClientException unavailable) {
            return new Availability(false);
        }
    }

    public Plan suggest(Map<String, Object> request) {
        if (!enabled) throw unavailable();
        if (!worker.tryAcquire())
            throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "El asistente está ocupado. Inténtalo más tarde.");
        try {
            var result =
                    http.post()
                            .uri("/certificates/suggest")
                            .body(request)
                            .retrieve()
                            .body(Plan.class);
            if (result == null) throw unavailable();
            return result;
        } catch (RestClientException invalid) {
            throw unavailable();
        } finally {
            worker.release();
        }
    }

    private ResponseStatusException unavailable() {
        return new ResponseStatusException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "El asistente no está disponible. Revisa la configuración y la cuota de Gemini.");
    }
}
