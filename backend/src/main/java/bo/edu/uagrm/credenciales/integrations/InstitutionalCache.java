package bo.edu.uagrm.credenciales.integrations;

import bo.edu.uagrm.credenciales.security.AeadKeyRing;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** Cache misses/failures cannot authorize access or change authoritative database state. */
@Component
public class InstitutionalCache {
    private final IntegrationSettings settings;
    private final ObjectProvider<StringRedisTemplate> redis;

    public InstitutionalCache(
            IntegrationSettings settings, ObjectProvider<StringRedisTemplate> redis) {
        this.settings = settings;
        this.redis = redis;
    }

    private AeadKeyRing vault() {
        return new AeadKeyRing("cache-v1", settings.get("redis.encryption-key"), "");
    }

    public String key(UUID tenant, UUID student, long revision) {
        try {
            var mac = Mac.getInstance("HmacSHA256");
            byte[] secret = Base64.getDecoder().decode(settings.get("redis.hmac-key"));
            if (secret.length != 32) throw new IllegalArgumentException();
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return "academic-source:v1:"
                    + HexFormat.of()
                            .formatHex(
                                    mac.doFinal(
                                            (tenant + ":" + student + ":" + revision)
                                                    .getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.GeneralSecurityException failure) {
            throw new IllegalStateException(failure);
        }
    }

    public Optional<byte[]> get(UUID tenant, UUID student, long revision) {
        if (!settings.enabled("redis")) return Optional.empty();
        try {
            String key = key(tenant, student, revision);
            String value = redis.getObject().opsForValue().get(key);
            return value == null || value.length() > 300_000
                    ? Optional.empty()
                    : Optional.of(vault().decrypt(key.getBytes(StandardCharsets.UTF_8), value));
        } catch (RuntimeException unavailable) {
            return Optional.empty();
        }
    }

    public void put(UUID tenant, UUID student, long revision, byte[] value) {
        if (!settings.enabled("redis") || value.length > 200_000) return;
        try {
            String key = key(tenant, student, revision);
            redis.getObject()
                    .opsForValue()
                    .set(
                            key,
                            vault().encrypt(key.getBytes(StandardCharsets.UTF_8), value),
                            Duration.ofSeconds(
                                    Math.max(
                                            1,
                                            Math.min(
                                                    3600,
                                                    settings.number("redis.ttl-seconds", 3600)))));
        } catch (RuntimeException unavailable) {
            /* Origin result is still usable; no personal data in logs. */
        }
    }
}
