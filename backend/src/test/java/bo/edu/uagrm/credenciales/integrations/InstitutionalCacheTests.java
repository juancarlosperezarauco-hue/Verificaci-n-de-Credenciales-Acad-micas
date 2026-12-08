package bo.edu.uagrm.credenciales.integrations;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.env.*;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.*;

import java.nio.charset.StandardCharsets;
import java.util.*;

class InstitutionalCacheTests {
    IntegrationSettings settings() {
        var env = new StandardEnvironment();
        env.getPropertySources()
                .addFirst(
                        new MapPropertySource(
                                "test",
                                Map.of(
                                        "app.integrations.redis.enabled",
                                        "true",
                                        "app.integrations.redis.encryption-key",
                                        Base64.getEncoder().encodeToString(new byte[32]),
                                        "app.integrations.redis.hmac-key",
                                        Base64.getEncoder().encodeToString(new byte[32]))));
        return new IntegrationSettings(env);
    }

    @Test
    void keysSeparateTenantsAndIdentityChangesAndFailuresBecomeCacheMisses() {
        var redis = mock(StringRedisTemplate.class);
        var provider = mock(ObjectProvider.class);
        when(provider.getObject()).thenReturn(redis);
        when(redis.opsForValue()).thenThrow(new IllegalStateException("unavailable"));
        var cache = new InstitutionalCache(settings(), provider);
        var tenant = UUID.randomUUID();
        var student = UUID.randomUUID();
        String key = cache.key(tenant, student, 1);
        assertFalse(key.contains(tenant.toString()));
        assertFalse(key.contains(student.toString()));
        assertNotEquals(key, cache.key(UUID.randomUUID(), student, 1));
        assertNotEquals(key, cache.key(tenant, student, 2));
        assertTrue(cache.get(tenant, student, 1).isEmpty());
        assertDoesNotThrow(
                () -> cache.put(tenant, student, 1, "data".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "REDIS_TEST_PORT", matches = "[0-9]+")
    void actualRedisContainsOnlyCiphertextAndTenantAndRevisionAreIsolated() {
        var factory =
                new LettuceConnectionFactory(
                        "127.0.0.1", Integer.parseInt(System.getenv("REDIS_TEST_PORT")));
        factory.afterPropertiesSet();
        factory.start();
        try {
            var template = new StringRedisTemplate(factory);
            var provider = mock(ObjectProvider.class);
            when(provider.getObject()).thenReturn(template);
            var cache = new InstitutionalCache(settings(), provider);
            var tenant = UUID.randomUUID();
            var student = UUID.randomUUID();
            byte[] value = "DEMO institutional snapshot".getBytes(StandardCharsets.UTF_8);
            cache.put(tenant, student, 1, value);
            assertArrayEquals(value, cache.get(tenant, student, 1).orElseThrow());
            String key = cache.key(tenant, student, 1);
            assertFalse(template.opsForValue().get(key).contains("snapshot"));
            assertTrue(template.getExpire(key) > 0 && template.getExpire(key) <= 3600);
            assertTrue(cache.get(UUID.randomUUID(), student, 1).isEmpty());
            assertTrue(cache.get(tenant, student, 2).isEmpty());
            template.delete(key);
        } finally {
            factory.destroy();
        }
    }
}
