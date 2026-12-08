package bo.edu.uagrm.credenciales;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import bo.edu.uagrm.credenciales.blockchain.BlockchainAnchorPort;
import bo.edu.uagrm.credenciales.security.UserPrincipal;
import bo.edu.uagrm.credenciales.storage.DocumentStoragePort;
import bo.edu.uagrm.credenciales.user.UserRole;

import com.fasterxml.jackson.databind.*;

import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.*;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.*;

@SpringBootTest(
        properties = {
            "app.integrations.blockchain.enabled=true",
            "app.integrations.blockchain.poll-ms=3600000"
        })
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdvancedIntegrationsTests {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired org.springframework.context.ApplicationContext context;
    @Autowired BlockchainAnchorPort blockchain;
    @Autowired PlatformTransactionManager transactions;
    @jakarta.persistence.PersistenceContext jakarta.persistence.EntityManager entityManager;
    @MockitoBean DocumentStoragePort storage;
    Map<String, byte[]> files = new HashMap<>();

    record Org(String token, UUID id) {}

    record Student(String token, UUID id) {}

    @BeforeEach
    void blobs() {
        when(storage.store(anyString(), any(), anyString()))
                .thenAnswer(i -> {
                    files.put(i.getArgument(0), i.getArgument(1));
                    return i.getArgument(0);
                });
        when(storage.load(anyString())).thenAnswer(i -> files.get(i.<String>getArgument(0)));
    }

    @Test
    void tenantPermissionsOutboxRollbackAndConsentAreEnforcedWithoutExternalServices()
            throws Exception {
        var owner = org();
        var other = org();
        var student = student(owner);
        var draft =
                call(
                        "POST",
                        "/api/credentials",
                        owner.token(),
                        Map.of(
                                "studentId",
                                student.id(),
                                "credentialType",
                                "CERTIFICADO",
                                "title",
                                "Taller DEMO"),
                        201);
        String id = draft.path("id").asText(), path = "/api/credentials/" + id;
        call("GET", path + "/evidence", other.token(), null, 404);
        call("POST", path + "/archive", other.token(), Map.of(), 404);
        call("POST", path + "/academic-check", other.token(), facts(), 404);
        call("GET", path + "/portable", other.token(), null, 404);
        call("GET", path + "/evidence", student.token(), null, 403);
        call("POST", path + "/anchor", student.token(), Map.of(), 403);
        mvc.perform(get(path + "/evidence")).andExpect(status().isUnauthorized());
        var readOnly =
                new UserPrincipal(
                        UUID.randomUUID(),
                        owner.id(),
                        "auditor@example.test",
                        "unused",
                        UserRole.AUDITOR,
                        true);
        mvc.perform(get(path + "/evidence").with(user(readOnly))).andExpect(status().isOk());
        mvc.perform(post(path + "/archive").with(user(readOnly))).andExpect(status().isForbidden());
        mvc.perform(
                        post(path + "/academic-check")
                                .with(user(readOnly))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(json.writeValueAsBytes(facts())))
                .andExpect(status().isForbidden());
        var check = call("POST", path + "/academic-check", owner.token(), facts(), 200);
        assertEquals("ACADEMIC_RULES_V1", check.path("engine").asText());
        assertTrue(check.path("reviewRequired").asBoolean());
        assertTrue(check.path("alerts").toString().contains("MISSING_PREREQUISITES"));
        call("POST", path + "/generate-document", owner.token(), Map.of(), 200);
        new TransactionTemplate(transactions)
                .executeWithoutResult(tx -> {
                    blockchain.anchor(owner.id(), UUID.fromString(id), "a".repeat(64));
                    entityManager.flush();
                    assertEquals(
                            1,
                            jdbc.queryForObject(
                                    "select count(*) from blockchain_anchor_tasks where id=?",
                                    Integer.class,
                                    UUID.fromString(id)));
                    tx.setRollbackOnly();
                });
        assertEquals(
                0,
                jdbc.queryForObject(
                        "select count(*) from blockchain_anchor_tasks where id=?",
                        Integer.class,
                        UUID.fromString(id)));
        call("PATCH", path + "/issue", owner.token(), Map.of(), 200);
        assertEquals(
                1,
                jdbc.queryForObject(
                        "select count(*) from blockchain_anchor_tasks where id=? and tenant_id=?"
                                + " and state='PENDING'",
                        Integer.class,
                        UUID.fromString(id),
                        owner.id()));
        call("POST", path + "/anchor", owner.token(), Map.of(), 200);
        assertEquals(
                1,
                jdbc.queryForObject(
                        "select count(*) from blockchain_anchor_tasks where id=?",
                        Integer.class,
                        UUID.fromString(id)));
        var evidence = call("GET", path + "/evidence", owner.token(), null, 200);
        assertEquals("PENDING", evidence.path("anchor").path("state").asText());
        call("POST", path + "/archive", owner.token(), Map.of(), 503);
        call("GET", path + "/portable", owner.token(), null, 503);
        var source = "/api/institution/students/" + student.id() + "/academic-source";
        call("POST", source, other.token(), Map.of("refresh", false), 404);
        call("POST", source, student.token(), Map.of("refresh", false), 403);
        call("POST", source, owner.token(), Map.of("refresh", false), 503);
        jdbc.update(
                "update student_consents set revoked_at=current_timestamp where student_id=? and"
                        + " tenant_id=?",
                student.id(),
                owner.id());
        call("POST", source, owner.token(), Map.of("refresh", false), 404);
        call("POST", path + "/academic-check", owner.token(), facts(), 404);
        call("GET", "/api/me/credentials/" + id + "/portable", student.token(), null, 503);
        var foreignStudent = student(other);
        call("GET", "/api/me/credentials/" + id + "/portable", foreignStudent.token(), null, 404);
        mvc.perform(get(path + "/evidence").header("Authorization", "Bearer " + owner.token()))
                .andExpect(header().string("Cache-Control", "no-store"));
    }

    Map<String, Object> facts() {
        return Map.of(
                "requiredPrerequisites", List.of("DEMO-REQ"), "completedPrerequisites", List.of());
    }

    JsonNode call(String method, String path, String token, Object body, int status)
            throws Exception {
        var request =
                request(org.springframework.http.HttpMethod.valueOf(method), path)
                        .header("Authorization", "Bearer " + token);
        if (body != null)
            request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(body));
        var response =
                mvc.perform(request).andExpect(status().is(status)).andReturn().getResponse();
        return response.getContentAsByteArray().length == 0
                ? json.createObjectNode()
                : json.readTree(response.getContentAsByteArray());
    }

    Org org() throws Exception {
        var response =
                call(
                        "POST",
                        "/api/auth/register",
                        "",
                        Map.of(
                                "organizationName",
                                "Institución DEMO",
                                "organizationSlug",
                                "integration-" + UUID.randomUUID(),
                                "institutionType",
                                "UNIVERSIDAD",
                                "email",
                                "admin@example.test",
                                "password",
                                "IntegrationTestPassword123!"),
                        201);
        ApprovedOrganizationFixture.approve(response, context);
        return new Org(
                response.path("token").asText(),
                UUID.fromString(response.path("tenantId").asText()));
    }

    Student student(Org owner) throws Exception {
        var input =
                new HashMap<String, Object>(
                        Map.of(
                                "email",
                                UUID.randomUUID() + "@example.test",
                                "password",
                                "IntegrationTestPassword123!",
                                "fullName",
                                "Estudiante DEMO",
                                "country",
                                "BO",
                                "documentType",
                                "CI",
                                "documentNumber",
                                UUID.randomUUID().toString(),
                                "dateOfBirth",
                                "2000-01-01",
                                "department",
                                "La Paz"));
        var response = call("POST", "/api/auth/student/register", "", input, 201);
        String token = response.path("token").asText();
        var profile = call("GET", "/api/me/profile", token, null, 200);
        UUID id = UUID.fromString(profile.path("id").asText());
        jdbc.update("update student_accounts set email_verified=true where id=?", id);
        call(
                "POST",
                "/api/students/redeem",
                owner.token(),
                Map.of("code", profile.path("searchCode").asText()),
                200);
        return new Student(token, id);
    }
}
