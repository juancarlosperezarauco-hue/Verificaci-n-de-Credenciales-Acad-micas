package bo.edu.uagrm.credenciales.integrations;

import bo.edu.uagrm.credenciales.audit.*;
import bo.edu.uagrm.credenciales.credential.*;
import bo.edu.uagrm.credenciales.security.AeadKeyRing;

import com.fasterxml.jackson.databind.ObjectMapper;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.Clock;
import java.util.*;

@Service
public class IpfsArchiveService {
    private static final java.util.concurrent.Semaphore IO_SLOTS =
            new java.util.concurrent.Semaphore(2);
    private final IpfsArchiveRepository archives;
    private final CredentialDocumentService documents;
    private final IntegrationSettings settings;
    private final ObjectMapper json;
    private final Clock clock;
    private final AuditTrail audit;

    public IpfsArchiveService(
            IpfsArchiveRepository archives,
            CredentialDocumentService documents,
            IntegrationSettings settings,
            ObjectMapper json,
            Clock clock,
            AuditTrail audit) {
        this.archives = archives;
        this.documents = documents;
        this.settings = settings;
        this.json = json;
        this.clock = clock;
        this.audit = audit;
    }

    public record Status(boolean archived, java.time.Instant archivedAt) {}

    @Transactional(readOnly = true)
    public Status status(UUID tenant, UUID credential) {
        return archives.findByIdAndTenantId(credential, tenant)
                .map(a -> new Status(true, a.createdAt))
                .orElse(new Status(false, null));
    }

    private AeadKeyRing vault() {
        if (!settings.enabled("ipfs") || settings.get("ipfs.encryption-key").isBlank())
            throw IntegrationHttp.unavailable();
        return new AeadKeyRing(
                settings.get("ipfs.key-id").isBlank() ? "ipfs-v1" : settings.get("ipfs.key-id"),
                settings.get("ipfs.encryption-key"),
                settings.get("ipfs.previous-keys"));
    }

    static byte[] aad(Credential c) {
        return ("ipfs:v1:" + c.getTenant().getId() + ":" + c.getId() + ":" + c.getDocumentHash())
                .getBytes(StandardCharsets.UTF_8);
    }

    @Transactional
    public Status archive(Credential c) {
        if (!IO_SLOTS.tryAcquire())
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.TOO_MANY_REQUESTS);
        try {
            return archiveContent(c);
        } finally {
            IO_SLOTS.release();
        }
    }

    private Status archiveContent(Credential c) {
        if (c.getStatus() == CredentialStatus.DRAFT)
            throw new IllegalArgumentException("Emite el documento antes de archivarlo.");
        var existing = archives.findByIdAndTenantId(c.getId(), c.getTenant().getId());
        if (existing.isPresent()) return new Status(true, existing.get().createdAt);
        var vault = vault();
        byte[] encrypted =
                vault.encrypt(aad(c), documents.readValidated(c)).getBytes(StandardCharsets.UTF_8);
        String boundary = "credential-" + UUID.randomUUID();
        byte[] start =
                ("--"
                                + boundary
                                + "\r\n"
                                + "Content-Disposition: form-data; name=\"file\";"
                                + " filename=\"encrypted.bin\"\r\n"
                                + "Content-Type: application/octet-stream\r\n\r\n")
                        .getBytes(StandardCharsets.US_ASCII);
        byte[] end = ("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.US_ASCII);
        byte[] body = new byte[start.length + encrypted.length + end.length];
        System.arraycopy(start, 0, body, 0, start.length);
        System.arraycopy(encrypted, 0, body, start.length, encrypted.length);
        System.arraycopy(end, 0, body, start.length + encrypted.length, end.length);
        try {
            var response =
                    json.readTree(
                            IntegrationHttp.post(
                                    settings.get("ipfs.url")
                                            + "/api/v0/add?cid-version=1&pin=true&wrap-with-directory=false",
                                    "multipart/form-data; boundary=" + boundary,
                                    null,
                                    body,
                                    4096));
            String cid = response.path("Hash").asText();
            if (!cid.matches("b[a-z2-7]{20,119}")) throw IntegrationHttp.unavailable();
            archives.save(
                    new IpfsArchive(
                            c.getId(),
                            c.getTenant().getId(),
                            c.getDocumentHash(),
                            cid,
                            clock.instant()));
            audit.record(
                    AuditAction.CREDENTIAL_ARCHIVED,
                    c.getTenant().getId(),
                    AuditTrail.Resource.CREDENTIAL,
                    c.getId());
            return new Status(true, clock.instant());
        } catch (java.io.IOException failure) {
            throw IntegrationHttp.unavailable();
        }
    }

    @Transactional
    public byte[] read(Credential c) {
        if (!IO_SLOTS.tryAcquire())
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.TOO_MANY_REQUESTS);
        try {
            return readContent(c);
        } finally {
            IO_SLOTS.release();
        }
    }

    private byte[] readContent(Credential c) {
        var encryption = vault();
        var archive =
                archives.findByIdAndTenantId(c.getId(), c.getTenant().getId())
                        .orElseThrow(bo.edu.uagrm.credenciales.shared.TenantAccess::missing);
        if (!archive.documentHash.equals(c.getDocumentHash()))
            throw new IllegalStateException("El documento cambió.");
        byte[] encrypted =
                IntegrationHttp.post(
                        settings.get("ipfs.url") + "/api/v0/cat?arg=" + archive.cid,
                        "application/octet-stream",
                        null,
                        new byte[0],
                        15 * 1024 * 1024);
        byte[] content = encryption.decrypt(aad(c), new String(encrypted, StandardCharsets.UTF_8));
        if (!documents.matches(c, content))
            throw new IllegalStateException("La integridad del archivo no coincide.");
        audit.record(
                AuditAction.CREDENTIAL_ARCHIVE_READ,
                c.getTenant().getId(),
                AuditTrail.Resource.CREDENTIAL,
                c.getId());
        return content;
    }
}
