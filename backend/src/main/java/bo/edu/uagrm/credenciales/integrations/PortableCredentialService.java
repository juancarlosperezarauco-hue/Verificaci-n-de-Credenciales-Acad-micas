package bo.edu.uagrm.credenciales.integrations;

import bo.edu.uagrm.credenciales.audit.*;
import bo.edu.uagrm.credenciales.credential.*;
import bo.edu.uagrm.credenciales.shared.TenantAccess;

import com.fasterxml.jackson.databind.*;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.security.interfaces.*;
import java.security.spec.*;
import java.time.Clock;
import java.util.*;

/** Platform attestation of its registry, not an accredited university's legal signature. */
@Service
public class PortableCredentialService {
    private final IntegrationSettings settings;
    private final CredentialRepository credentials;
    private final TenantAccess access;
    private final ObjectMapper json;
    private final Clock clock;
    private final AuditTrail audit;
    private final PrivateKey privateKey;
    private final RSAPublicKey publicKey;
    private final String keyId;

    public PortableCredentialService(
            IntegrationSettings settings,
            CredentialRepository credentials,
            TenantAccess access,
            ObjectMapper json,
            Clock clock,
            AuditTrail audit) {
        this.settings = settings;
        this.credentials = credentials;
        this.access = access;
        this.json = json;
        this.clock = clock;
        this.audit = audit;
        if (!settings.enabled("portable")) {
            privateKey = null;
            publicKey = null;
            keyId = null;
            return;
        }
        try {
            var factory = KeyFactory.getInstance("RSA");
            privateKey =
                    factory.generatePrivate(
                            new PKCS8EncodedKeySpec(
                                    pem(settings.get("portable.private-key-file"))));
            publicKey =
                    (RSAPublicKey)
                            factory.generatePublic(
                                    new X509EncodedKeySpec(
                                            pem(settings.get("portable.public-key-file"))));
            if (publicKey.getModulus().bitLength() < 3072
                    || !((RSAPrivateKey) privateKey).getModulus().equals(publicKey.getModulus()))
                throw new IllegalArgumentException();
            keyId = base64(MessageDigest.getInstance("SHA-256").digest(publicKey.getEncoded()));
            var uri = java.net.URI.create(issuer());
            if (uri.getHost() == null
                    || uri.getUserInfo() != null
                    || uri.getQuery() != null
                    || uri.getFragment() != null
                    || !uri.getScheme().equals("https")) throw new IllegalArgumentException();
        } catch (Exception failure) {
            throw new IllegalStateException(
                    "Configura un emisor HTTPS y un par RSA privado para credenciales portables; no"
                            + " reutilices claves de acceso.");
        }
    }

    private static byte[] pem(String path) throws java.io.IOException {
        if (Files.size(Path.of(path)) > 16_384) throw new IllegalArgumentException();
        return Base64.getDecoder()
                .decode(
                        Files.readString(Path.of(path))
                                .replaceAll("-----[^-]+-----", "")
                                .replaceAll("\\s", ""));
    }

    public boolean configured() {
        return privateKey != null;
    }

    private String issuer() {
        return settings.get("portable.issuer");
    }

    private static String base64(byte[] value) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value);
    }

    private Map<String, Object> claims(Credential c) {
        return Map.of(
                "@context",
                        List.of(
                                "https://www.w3.org/ns/credentials/v2",
                                Map.of(
                                        "@vocab",
                                        issuer() + "/vocab#",
                                        "name",
                                        "https://schema.org/name")),
                "id", "urn:uuid:" + c.getId(),
                "type", List.of("VerifiableCredential", "AcademicCredential"),
                "issuer",
                        Map.of(
                                "id",
                                issuer(),
                                "name",
                                "Plataforma de Verificación de Credenciales Académicas"),
                "iss", issuer(),
                "validFrom", c.getIssuedAt().toString(),
                "credentialSubject",
                        Map.of(
                                "name",
                                c.getHolderName(),
                                "achievement",
                                c.getTitle(),
                                "documentType",
                                c.getCredentialType(),
                                "documentHash",
                                c.getDocumentHash(),
                                "awardedBy",
                                Map.of(
                                        "id",
                                        "urn:uuid:" + c.getTenant().getId(),
                                        "name",
                                        c.getTenant().getName())),
                "credentialStatus",
                        Map.of(
                                "id",
                                issuer() + "/status/" + c.getVerificationCode(),
                                "type",
                                "RegistryCredentialStatus"));
    }

    @Transactional
    public byte[] export(Credential c) {
        if (!configured()) throw IntegrationHttp.unavailable();
        if (c.getStatus() != CredentialStatus.ISSUED || c.getReplacedById() != null)
            throw new IllegalArgumentException("Solo se exportan credenciales emitidas vigentes.");
        access.active(c.getTenant().getId());
        try {
            String head =
                    base64(
                            json.writeValueAsBytes(
                                    Map.of("alg", "RS256", "typ", "vc+jwt", "kid", keyId)));
            String payload = base64(json.writeValueAsBytes(claims(c)));
            var signer = Signature.getInstance("SHA256withRSA");
            signer.initSign(privateKey);
            signer.update((head + "." + payload).getBytes(StandardCharsets.US_ASCII));
            audit.record(
                    AuditAction.CREDENTIAL_PORTABLE_EXPORTED,
                    c.getTenant().getId(),
                    AuditTrail.Resource.CREDENTIAL,
                    c.getId());
            return (head + "." + payload + "." + base64(signer.sign()))
                    .getBytes(StandardCharsets.US_ASCII);
        } catch (GeneralSecurityException | java.io.IOException failure) {
            throw IntegrationHttp.unavailable();
        }
    }

    public Map<String, Object> keys() {
        if (!configured()) return Map.of("keys", List.of());
        return Map.of(
                "keys",
                List.of(
                        Map.of(
                                "kty",
                                "RSA",
                                "use",
                                "sig",
                                "alg",
                                "RS256",
                                "kid",
                                keyId,
                                "n",
                                unsigned(publicKey.getModulus()),
                                "e",
                                unsigned(publicKey.getPublicExponent()))));
    }

    private static String unsigned(java.math.BigInteger value) {
        byte[] bytes = value.toByteArray();
        return base64(bytes[0] == 0 ? Arrays.copyOfRange(bytes, 1, bytes.length) : bytes);
    }

    public record Check(
            boolean signatureValid,
            boolean registryValid,
            String registryStatus,
            String issuerStatus,
            String detail) {}

    @Transactional(readOnly = true)
    public Check verify(String token) {
        if (!configured()) throw IntegrationHttp.unavailable();
        boolean signatureValid = false;
        try {
            if (token == null || token.length() > 16_384) throw new IllegalArgumentException();
            var parts = token.split("\\.", -1);
            if (parts.length != 3) throw new IllegalArgumentException();
            var decoder = Base64.getUrlDecoder();
            var header = json.readTree(decoder.decode(parts[0]));
            if (header.size() != 3
                    || !header.path("alg").asText().equals("RS256")
                    || !header.path("typ").asText().equals("vc+jwt")
                    || !header.path("kid").asText().equals(keyId))
                throw new IllegalArgumentException();
            var signer = Signature.getInstance("SHA256withRSA");
            signer.initVerify(publicKey);
            signer.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
            if (!signer.verify(decoder.decode(parts[2]))) throw new IllegalArgumentException();
            signatureValid = true;
            var claim = json.readTree(decoder.decode(parts[1]));
            UUID id = UUID.fromString(claim.path("id").asText().replaceFirst("^urn:uuid:", ""));
            var c = credentials.findById(id).orElseThrow();
            if (!claim.equals(json.valueToTree(claims(c)))
                    || c.getIssuedAt() == null
                    || c.getIssuedAt().isAfter(clock.instant()))
                throw new IllegalArgumentException();
            boolean active;
            try {
                access.active(c.getTenant().getId());
                active = true;
            } catch (org.springframework.web.server.ResponseStatusException inactive) {
                active = false;
            }
            boolean valid =
                    active
                            && c.getStatus() == CredentialStatus.ISSUED
                            && c.getReplacedById() == null;
            return new Check(
                    true,
                    valid,
                    c.getStatus().name(),
                    active ? "ACTIVE" : "INACTIVE",
                    "Firma de la plataforma; la confianza y acreditación institucional se evalúan"
                            + " por separado.");
        } catch (Exception invalid) {
            return new Check(
                    signatureValid,
                    false,
                    "UNKNOWN",
                    "UNKNOWN",
                    signatureValid
                            ? "Firma íntegra, pero el registro no coincide o no está disponible."
                            : "Credencial no reconocida, alterada o firmada con otra clave.");
        }
    }
}
