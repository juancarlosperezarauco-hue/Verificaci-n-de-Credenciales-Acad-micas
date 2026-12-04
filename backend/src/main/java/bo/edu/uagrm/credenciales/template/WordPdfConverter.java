package bo.edu.uagrm.credenciales.template;

import bo.edu.uagrm.credenciales.credential.PdfSafety;

import com.lowagie.text.pdf.PdfReader;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.*;
import java.net.http.*;
import java.time.Duration;

@Service
public class WordPdfConverter {
    private final URI endpoint;
    private final PdfSafety safety;
    private final HttpClient http =
            HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(3))
                    .followRedirects(HttpClient.Redirect.NEVER)
                    .build();

    public WordPdfConverter(
            @Value("${app.documents.converter-url:}") String url, PdfSafety safety) {
        this.safety = safety;
        endpoint = url.isBlank() ? null : URI.create(url);
        // Deployment-owned address only; callers can never select a destination.
        if (endpoint != null
                && (!SetHolder.HOSTS.contains(endpoint.getHost())
                        || !"http".equals(endpoint.getScheme())
                        || endpoint.getUserInfo() != null
                        || endpoint.getQuery() != null))
            throw new IllegalStateException("Dirección privada del convertidor no válida.");
    }

    public byte[] convert(byte[] docx) {
        if (endpoint == null)
            throw new IllegalStateException(
                    "El convertidor Word no está activo. Utiliza una plantilla de texto o configura el servicio de documentos.");
        var request =
                HttpRequest.newBuilder(endpoint.resolve("/convert"))
                        .timeout(Duration.ofSeconds(40))
                        .header("Content-Type", WordCertificateModel.MIME)
                        .POST(HttpRequest.BodyPublishers.ofByteArray(docx))
                        .build();
        try {
            var response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
            try (var input = response.body()) {
                if (response.statusCode() != 200)
                    throw new IllegalArgumentException(
                            "No se pudo convertir el Word. Comprueba el diseño y vuelve a intentarlo.");
                byte[] pdf = input.readNBytes(PdfSafety.MAX_BYTES + 1);
                pdf = withoutInitialPageDestination(pdf);
                safety.validate(pdf);
                try (var reader = new PdfReader(pdf)) {
                    if (reader.getNumberOfPages() != 1)
                        throw new IllegalArgumentException(
                                "El certificado Word debe caber en una página. Reduce el contenido y revisa la vista previa.");
                }
                return pdf;
            }
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("La conversión fue interrumpida.");
        } catch (Exception e) {
            throw new IllegalStateException(
                    "El convertidor Word no está disponible. Inténtalo más tarde.");
        }
    }

    /**
     * LibreOffice writes a page destination array. Remove only that view hint; executable action
     * dictionaries remain intact and are rejected by PdfSafety.
     */
    static byte[] withoutInitialPageDestination(byte[] pdf) throws java.io.IOException {
        if (pdf.length > PdfSafety.MAX_BYTES)
            throw new IllegalArgumentException("El PDF supera 10 MiB.");
        try (var reader = new PdfReader(pdf);
                var output = new java.io.ByteArrayOutputStream()) {
            if (reader.getCatalog().get(com.lowagie.text.pdf.PdfName.OPENACTION)
                    instanceof com.lowagie.text.pdf.PdfArray) {
                reader.getCatalog().remove(com.lowagie.text.pdf.PdfName.OPENACTION);
                new com.lowagie.text.pdf.PdfStamper(reader, output).close();
                return output.toByteArray();
            }
            return pdf;
        }
    }

    private static class SetHolder {
        static final java.util.Set<String> HOSTS =
                java.util.Set.of("document-service", "localhost", "127.0.0.1");
    }
}
