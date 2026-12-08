package bo.edu.uagrm.credenciales.integrations;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import bo.edu.uagrm.credenciales.audit.AuditTrail;
import bo.edu.uagrm.credenciales.credential.*;
import bo.edu.uagrm.credenciales.identity.StudentAccount;
import bo.edu.uagrm.credenciales.shared.TenantAccess;
import bo.edu.uagrm.credenciales.tenant.*;

import com.fasterxml.jackson.databind.ObjectMapper;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.env.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.time.*;
import java.util.*;

class PortableCredentialTests {
    @TempDir Path temp;

    @Test
    void jwsUsesSeparateAsymmetricKeyAndChecksRegistryRevocationAndSuspension() throws Exception {
        var generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(3072);
        var key = generator.generateKeyPair();
        Path secret = temp.resolve("signing.pem"), pub = temp.resolve("public.pem");
        Files.writeString(
                secret, Base64.getEncoder().encodeToString(key.getPrivate().getEncoded()));
        Files.writeString(pub, Base64.getEncoder().encodeToString(key.getPublic().getEncoded()));
        var env = new StandardEnvironment();
        env.getPropertySources()
                .addFirst(
                        new MapPropertySource(
                                "test",
                                Map.of(
                                        "app.integrations.portable.enabled",
                                        "true",
                                        "app.integrations.portable.issuer",
                                        "https://credentials.example.test/api/public/portable",
                                        "app.integrations.portable.private-key-file",
                                        secret.toString(),
                                        "app.integrations.portable.public-key-file",
                                        pub.toString())));
        var repo = mock(CredentialRepository.class);
        var access = mock(TenantAccess.class);
        var json = new ObjectMapper().findAndRegisterModules();
        var service =
                new PortableCredentialService(
                        new IntegrationSettings(env),
                        repo,
                        access,
                        json,
                        Clock.systemUTC(),
                        mock(AuditTrail.class));
        var c = credential();
        when(repo.findById(c.getId())).thenReturn(Optional.of(c));
        assertThrows(IllegalArgumentException.class, () -> service.export(c));
        c.issue("CRED-DEMO", "pending:demo");
        String token = new String(service.export(c), StandardCharsets.US_ASCII);
        assertTrue(service.verify(token).signatureValid());
        assertTrue(service.verify(token).registryValid());
        when(repo.findById(c.getId())).thenReturn(Optional.empty());
        assertTrue(service.verify(token).signatureValid());
        assertFalse(service.verify(token).registryValid());
        when(repo.findById(c.getId())).thenReturn(Optional.of(c));
        var parts = token.split("\\.");
        var header = json.readTree(Base64.getUrlDecoder().decode(parts[0]));
        assertEquals("vc+jwt", header.path("typ").asText());
        assertEquals("RS256", header.path("alg").asText());
        var verifier = Signature.getInstance("SHA256withRSA");
        verifier.initVerify(key.getPublic());
        verifier.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
        assertTrue(verifier.verify(Base64.getUrlDecoder().decode(parts[2])));
        String decoded =
                new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
        assertFalse(decoded.contains("PRIVATE-DOCUMENT"));
        assertFalse(decoded.contains("student@example.test"));
        assertFalse(decoded.contains("passwordHash"));
        assertEquals(
                "https://www.w3.org/ns/credentials/v2",
                json.readTree(decoded).path("@context").get(0).asText());
        String tampered =
                parts[0]
                        + "."
                        + Base64.getUrlEncoder()
                                .withoutPadding()
                                .encodeToString(
                                        decoded.replace("Estudiante DEMO", "Otra persona")
                                                .getBytes(StandardCharsets.UTF_8))
                        + "."
                        + parts[2];
        assertFalse(service.verify(tampered).signatureValid());
        assertFalse(service.verify("eyJhbGciOiJub25lIn0.e30.").signatureValid());
        assertFalse(service.keys().toString().contains("PRIVATE"));
        doThrow(TenantAccess.missing()).when(access).active(c.getTenant().getId());
        assertFalse(service.verify(token).registryValid());
        assertTrue(service.verify(token).signatureValid());
        doReturn(c.getTenant()).when(access).active(c.getTenant().getId());
        c.revoke("Ensayo de revocación");
        var check = service.verify(token);
        assertTrue(check.signatureValid());
        assertFalse(check.registryValid());
        assertEquals("REVOKED", check.registryStatus());
        assertThrows(IllegalArgumentException.class, () -> service.export(c));
    }

    @Test
    void disabledFeatureDoesNotGenerateEphemeralSigningKeys() {
        var service =
                new PortableCredentialService(
                        new IntegrationSettings(new StandardEnvironment()),
                        mock(CredentialRepository.class),
                        mock(TenantAccess.class),
                        new ObjectMapper(),
                        Clock.systemUTC(),
                        mock(AuditTrail.class));
        assertFalse(service.configured());
        assertEquals(Map.of("keys", List.of()), service.keys());
        assertThrows(
                org.springframework.web.server.ResponseStatusException.class,
                () -> service.export(credential()));
    }

    static Credential credential() {
        var tenant = new Tenant("Institución DEMO", "demo", InstitutionType.UNIVERSIDAD);
        var student =
                new StudentAccount(
                        "Estudiante DEMO",
                        "BO",
                        "CI",
                        "PRIVATE-DOCUMENT",
                        LocalDate.of(2000, 1, 1),
                        "La Paz",
                        "student@example.test",
                        "unused");
        var c = new Credential(tenant, student, "CERTIFICADO", "Taller DEMO");
        c.attachDocument("object", "certificado.pdf", "application/pdf", "a".repeat(64));
        return c;
    }
}
