package bo.edu.uagrm.credenciales.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

/** Distinguishes an absent session from insufficient access without disclosing account state. */
final class ApiSecurityErrors {
    private ApiSecurityErrors() {}

    static void write(HttpServletResponse response, ObjectMapper json, int status) throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        if (status == 401) response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        json.writeValue(response.getOutputStream(), Map.of(
                "timestamp", Instant.now().toString(),
                "code", status == 401 ? "AUTHENTICATION_REQUIRED" : "ACCESS_DENIED",
                "message", status == 401
                        ? "Tu sesión terminó. Inicia sesión nuevamente."
                        : "Tu cuenta no tiene acceso a esta operación."));
    }
}
