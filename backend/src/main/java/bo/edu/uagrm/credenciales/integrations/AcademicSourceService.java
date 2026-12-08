package bo.edu.uagrm.credenciales.integrations;

import bo.edu.uagrm.credenciales.audit.*;
import bo.edu.uagrm.credenciales.shared.TenantAccess;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zaxxer.hikari.*;

import jakarta.annotation.PreDestroy;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.*;

@Service
public class AcademicSourceService {
    private final IntegrationSettings settings;
    private final TenantAccess access;
    private final InstitutionalCache cache;
    private final ObjectMapper json;
    private final AuditTrail audit;
    private final Clock clock;
    private final AcademicSourceAccess sourceAccess;
    private final HikariDataSource pool;
    private final AcademicSourceJdbc source;

    public AcademicSourceService(
            IntegrationSettings settings,
            TenantAccess access,
            InstitutionalCache cache,
            ObjectMapper json,
            AuditTrail audit,
            Clock clock,
            AcademicSourceAccess sourceAccess) {
        this.settings = settings;
        this.access = access;
        this.cache = cache;
        this.json = json;
        this.audit = audit;
        this.clock = clock;
        this.sourceAccess = sourceAccess;
        if (!settings.enabled("informix")) {
            pool = null;
            source = null;
            return;
        }
        String url = settings.get("informix.url");
        if (!url.startsWith("jdbc:informix-sqli:")
                || !url.toUpperCase(Locale.ROOT).contains("SSLCONNECTION=TRUE")
                || !settings.get("informix.username").equals("trazabilidad_ro"))
            throw new IllegalStateException(
                    "Informix requiere TLS y el usuario trazabilidad_ro con permisos SELECT"
                            + " concedidos por su DBA.");
        var config = new HikariConfig();
        config.setPoolName("institutional-readonly");
        config.setJdbcUrl(url);
        config.setDriverClassName("com.informix.jdbc.IfxDriver");
        config.setUsername(settings.get("informix.username"));
        config.setPassword(settings.get("informix.password"));
        config.setMaximumPoolSize(2);
        config.setMinimumIdle(0);
        config.setConnectionTimeout(4000);
        config.setValidationTimeout(2000);
        config.setInitializationFailTimeout(-1);
        config.setReadOnly(true);
        pool = new HikariDataSource(config);
        source = new AcademicSourceJdbc(pool, settings.get("informix.view"));
    }

    @PreDestroy
    void close() {
        if (pool != null) pool.close();
    }

    public record Snapshot(Instant fetchedAt, String source, List<AcademicSourceJdbc.Row> rows) {}

    @Transactional
    public Snapshot lookup(UUID tenant, UUID student, boolean refresh) {
        // Rechecked before each cache read: revocation immediately removes access.
        var account = access.linked(student, tenant, false);
        if (!settings.enabled("informix")
                || !tenant.toString().equals(settings.get("informix.tenant-id")))
            throw IntegrationHttp.unavailable();
        account = sourceAccess.authorize(tenant, student);
        if (!account.isProfileComplete())
            throw new IllegalArgumentException("Completa la identificación del estudiante.");
        if (!refresh) {
            var cached = cache.get(tenant, student, account.getIdentityRevision());
            if (cached.isPresent())
                try {
                    var result = json.readValue(cached.get(), Snapshot.class);
                    if (result.fetchedAt().isAfter(clock.instant().minusSeconds(3600))
                            && !result.fetchedAt().isAfter(clock.instant())) {
                        record(tenant, student);
                        return result;
                    }
                } catch (java.io.IOException ignored) {
                    /* Cache corruption falls back to the source. */
                }
        }
        var result =
                new Snapshot(
                        clock.instant(),
                        "INSTITUTIONAL_VIEW",
                        source.lookup(
                                account.getCountry(),
                                account.getDocumentType(),
                                account.getDocumentNumber()));
        // Check again after external I/O, before exposing or caching data.
        sourceAccess.authorize(tenant, student);
        try {
            cache.put(
                    tenant, student, account.getIdentityRevision(), json.writeValueAsBytes(result));
        } catch (java.io.IOException ignored) {
            /* Cache is optional. */
        }
        record(tenant, student);
        return result;
    }

    private void record(UUID tenant, UUID student) {
        audit.record(
                AuditAction.ACADEMIC_SOURCE_READ, tenant, AuditTrail.Resource.ACCOUNT, student);
    }
}
