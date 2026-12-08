package bo.edu.uagrm.credenciales.integrations;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.*;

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
        return post(url, contentType, token, body, maxBytes, Duration.ofSeconds(35));
    }

    static byte[] post(
            String url,
            String contentType,
            String token,
            byte[] body,
            int maxBytes,
            Duration deadline) {
        CompletableFuture<HttpResponse<byte[]>> pending = null;
        try {
            URI uri = URI.create(url);
            if (uri.getHost() == null
                    || uri.getUserInfo() != null
                    || !(uri.getScheme().equals("http") || uri.getScheme().equals("https")))
                throw new IllegalArgumentException();
            var builder =
                    HttpRequest.newBuilder(uri)
                            .timeout(deadline)
                            .header("Content-Type", contentType);
            if (token != null && !token.isBlank()) builder.header("X-Service-Token", token);
            pending =
                    CLIENT.sendAsync(
                            builder.POST(HttpRequest.BodyPublishers.ofByteArray(body)).build(),
                            info -> new BoundedBody(maxBytes, info.statusCode() != 200));
            // Covers body delivery as well as headers: a slow trickle cannot occupy an I/O slot
            // forever.
            return pending.get(deadline.toMillis(), TimeUnit.MILLISECONDS).body();
        } catch (InterruptedException interrupted) {
            if (pending != null) pending.cancel(true);
            Thread.currentThread().interrupt();
            throw unavailable();
        } catch (ExecutionException
                | TimeoutException
                | CancellationException
                | IllegalArgumentException failure) {
            if (pending != null) pending.cancel(true);
            throw unavailable();
        }
    }

    private static final class BoundedBody implements HttpResponse.BodySubscriber<byte[]> {
        private final CompletableFuture<byte[]> result = new CompletableFuture<>();
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        private final int limit;
        private final boolean reject;
        private Flow.Subscription subscription;

        BoundedBody(int limit, boolean reject) {
            this.limit = limit;
            this.reject = reject;
        }

        @Override
        public CompletionStage<byte[]> getBody() {
            return result;
        }

        @Override
        public void onSubscribe(Flow.Subscription value) {
            subscription = value;
            if (reject) {
                subscription.cancel();
                result.completeExceptionally(new IOException("Upstream rejected"));
            } else value.request(1);
        }

        @Override
        public void onNext(List<ByteBuffer> chunks) {
            for (var chunk : chunks) {
                if (chunk.remaining() > limit - bytes.size()) {
                    subscription.cancel();
                    result.completeExceptionally(new IOException("Response exceeds budget"));
                    return;
                }
                byte[] value = new byte[chunk.remaining()];
                chunk.get(value);
                bytes.writeBytes(value);
            }
            subscription.request(1);
        }

        @Override
        public void onError(Throwable failure) {
            result.completeExceptionally(failure);
        }

        @Override
        public void onComplete() {
            result.complete(bytes.toByteArray());
        }
    }

    public static ResponseStatusException unavailable() {
        return new ResponseStatusException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "La integración no está disponible o no está configurada.");
    }
}
