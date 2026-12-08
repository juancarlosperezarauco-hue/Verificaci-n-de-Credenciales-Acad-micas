package bo.edu.uagrm.credenciales;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import bo.edu.uagrm.credenciales.credential.*;
import bo.edu.uagrm.credenciales.identity.*;
import bo.edu.uagrm.credenciales.security.UserPrincipal;
import bo.edu.uagrm.credenciales.tenant.*;
import bo.edu.uagrm.credenciales.user.UserRole;

import com.fasterxml.jackson.databind.ObjectMapper;

import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.nio.file.*;
import java.security.*;
import java.time.LocalDate;
import java.util.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class PortablePublicVerificationTests {
    record Keys(Path folder, Path secret, Path publicKey) {}

    private static final Keys KEYS = keys();

    static Keys keys() {
        try {
            var folder = Files.createTempDirectory("portable-public-test-");
            var generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(3072);
            var pair = generator.generateKeyPair();
            Path secret = folder.resolve("private.pem"), pub = folder.resolve("public.pem");
            Files.writeString(
                    secret, Base64.getEncoder().encodeToString(pair.getPrivate().getEncoded()));
            Files.writeString(
                    pub, Base64.getEncoder().encodeToString(pair.getPublic().getEncoded()));
            return new Keys(folder, secret, pub);
        } catch (Exception failure) {
            throw new IllegalStateException("Cannot prepare test signing key", failure);
        }
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry values) {
        values.add("app.integrations.portable.enabled", () -> "true");
        values.add(
                "app.integrations.portable.issuer",
                () -> "https://example.test/api/public/portable");
        values.add("app.integrations.portable.private-key-file", () -> KEYS.secret().toString());
        values.add("app.integrations.portable.public-key-file", () -> KEYS.publicKey().toString());
    }

    @AfterAll
    static void removeTestKeys() throws Exception {
        Files.deleteIfExists(KEYS.secret());
        Files.deleteIfExists(KEYS.publicKey());
        Files.deleteIfExists(KEYS.folder());
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired TenantRepository tenants;
    @Autowired StudentAccountRepository students;
    @Autowired CredentialRepository credentials;
    @jakarta.persistence.PersistenceContext jakarta.persistence.EntityManager entityManager;

    @Test
    void anonymousVerifierChecksRealSignedCredentialAndCurrentRevocationButCannotExportOrWrite()
            throws Exception {
        var tenant =
                tenants.saveAndFlush(
                        new Tenant(
                                "Institución DEMO",
                                "portable-" + UUID.randomUUID(),
                                InstitutionType.UNIVERSIDAD));
        var student =
                students.saveAndFlush(
                        new StudentAccount(
                                "Estudiante DEMO",
                                "BO",
                                "CI",
                                "DEMO-" + UUID.randomUUID(),
                                LocalDate.of(2000, 1, 1),
                                "La Paz",
                                UUID.randomUUID() + "@example.test",
                                "unused"));
        var c = new Credential(tenant, student, "CERTIFICADO", "Taller DEMO");
        c.attachDocument("test-object", "demo.pdf", "application/pdf", "a".repeat(64));
        c.issue("CRED-" + UUID.randomUUID().toString().replace("-", ""), "pending:demo");
        credentials.saveAndFlush(c);
        UUID id = c.getId(), tenantId = tenant.getId();
        entityManager.clear();
        var principal =
                new UserPrincipal(
                        UUID.randomUUID(),
                        tenantId,
                        "admin@example.test",
                        "unused",
                        UserRole.TENANT_ADMIN,
                        true);
        String token =
                mvc.perform(get("/api/credentials/{id}/portable", id).with(user(principal)))
                        .andExpect(status().isOk())
                        .andExpect(header().string("Cache-Control", "no-store"))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        mvc.perform(get("/api/public/portable/keys").with(anonymous()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.keys[0].alg").value("RS256"));
        mvc.perform(
                        post("/api/public/portable/verify")
                                .with(anonymous())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(json.writeValueAsBytes(Map.of("credential", token))))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.signatureValid").value(true))
                .andExpect(jsonPath("$.registryValid").value(true));
        String[] parts = token.split("\\.");
        String changed = parts[0] + ".e30." + parts[2];
        mvc.perform(
                        post("/api/public/portable/verify")
                                .with(anonymous())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(json.writeValueAsBytes(Map.of("credential", changed))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.signatureValid").value(false))
                .andExpect(jsonPath("$.registryValid").value(false));
        credentials.findById(id).orElseThrow().revoke("Revocación de ensayo");
        mvc.perform(
                        post("/api/public/portable/verify")
                                .with(anonymous())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(json.writeValueAsBytes(Map.of("credential", token))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.signatureValid").value(true))
                .andExpect(jsonPath("$.registryValid").value(false))
                .andExpect(jsonPath("$.registryStatus").value("REVOKED"));
        mvc.perform(get("/api/credentials/{id}/portable", id).with(anonymous()))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/credentials/{id}/archive", id).with(anonymous()))
                .andExpect(status().isUnauthorized());
        mvc.perform(patch("/api/credentials/{id}/issue", id).with(anonymous()))
                .andExpect(status().isUnauthorized());
        mvc.perform(
                        post("/api/public/portable/unknown")
                                .with(anonymous())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(
                        post("/api/public/portable/verify")
                                .with(anonymous())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{}"))
                .andExpect(status().isBadRequest());
    }
}
