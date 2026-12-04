package bo.edu.uagrm.credenciales;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import bo.edu.uagrm.credenciales.blockchain.BlockchainAnchorPort;
import bo.edu.uagrm.credenciales.storage.DocumentStoragePort;
import bo.edu.uagrm.credenciales.template.WordCertificateModel;

import com.fasterxml.jackson.databind.*;

import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.*;
import java.util.concurrent.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ActivityCertificateIntegrationTests {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired org.springframework.context.ApplicationContext context;
    @MockitoBean DocumentStoragePort storage;
    @MockitoBean BlockchainAnchorPort blockchain;
    final Map<String, byte[]> blobs = new ConcurrentHashMap<>();
    static final String PASSWORD = "ActivityTestPassword123!";

    record Org(String token, String id, String slug) {}

    record Student(String token, String id, String code) {}

    @BeforeEach
    void files() {
        blobs.clear();
        when(storage.store(anyString(), any(), anyString()))
                .thenAnswer(i -> {
                    blobs.put(i.getArgument(0), i.getArgument(1));
                    return i.getArgument(0);
                });
        when(storage.load(anyString())).thenAnswer(i -> blobs.get(i.<String>getArgument(0)));
        when(blockchain.anchor(any(), any(), any())).thenReturn("pending:activity");
    }

    JsonNode call(String method, String path, String token, Object body, int expected)
            throws Exception {
        var b =
                request(org.springframework.http.HttpMethod.valueOf(method), path)
                        .header("Authorization", "Bearer " + token);
        if (body != null)
            b.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        var r = mvc.perform(b).andExpect(status().is(expected)).andReturn().getResponse();
        return r.getContentAsByteArray().length == 0
                ? json.createObjectNode()
                : json.readTree(r.getContentAsString());
    }

    Org org() throws Exception {
        String slug = "activity-" + UUID.randomUUID();
        var r =
                call(
                        "POST",
                        "/api/auth/register",
                        "",
                        Map.of(
                                "organizationName",
                                "Institución de ensayo",
                                "organizationSlug",
                                slug,
                                "institutionType",
                                "UNIVERSIDAD",
                                "email",
                                "admin@example.test",
                                "password",
                                PASSWORD),
                        201);
        ApprovedOrganizationFixture.approve(r, context);
        return new Org(r.get("token").asText(), r.get("tenantId").asText(), slug);
    }

    Student student(Org o) throws Exception {
        var r =
                call(
                        "POST",
                        "/api/auth/student/register",
                        "",
                        Map.of(
                                "email",
                                UUID.randomUUID() + "@example.test",
                                "password",
                                PASSWORD,
                                "fullName",
                                "Estudiante de ensayo",
                                "country",
                                "BO",
                                "documentType",
                                "CI",
                                "documentNumber",
                                UUID.randomUUID().toString(),
                                "dateOfBirth",
                                "2000-05-12",
                                "department",
                                "La Paz"),
                        201);
        String token = r.get("token").asText();
        var own = call("GET", "/api/me/profile", token, null, 200);
        jdbc.update(
                "update student_accounts set email_verified=true where id=?",
                UUID.fromString(own.get("id").asText()));
        var s = new Student(token, own.get("id").asText(), own.get("searchCode").asText());
        call("POST", "/api/students/redeem", o.token, Map.of("code", s.code), 200);
        return s;
    }

    JsonNode activity(Org o) throws Exception {
        return call(
                "POST",
                "/api/institution/activities",
                o.token,
                Map.of(
                        "operationKey",
                        UUID.randomUUID(),
                        "name",
                        "Taller de programación",
                        "kind",
                        "Taller"),
                201);
    }

    Map<String, Object> payload(Student s) {
        return new HashMap<>(
                Map.of(
                        "operationKey",
                        UUID.randomUUID(),
                        "credentialType",
                        "RECONOCIMIENTO",
                        "title",
                        "Participación destacada",
                        "commonFields",
                        List.of(Map.of("label", "Duración", "value", "40 horas")),
                        "recipients",
                        List.of(
                                Map.of(
                                        "studentId",
                                        s.id,
                                        "fields",
                                        List.of(
                                                Map.of(
                                                        "label",
                                                        "Modalidad",
                                                        "value",
                                                        "Presencial"))))));
    }

    @Test
    void createsOptionalContextSnapshotsAndIdempotentDraftsWithoutChangingGlobalIdentity()
            throws Exception {
        var o = org();
        var s = student(o);
        var a = activity(o);
        String path = "/api/institution/activities/" + a.get("id").asText();
        var input = payload(s);
        var before = call("GET", "/api/me/profile", s.token, null, 200);
        var docs = call("POST", path + "/drafts", o.token, input, 201);
        String id = docs.get(0).get("id").asText();
        assertEquals("DRAFT", docs.get(0).get("status").asText());
        assertEquals(a.get("id").asText(), docs.get(0).get("activityId").asText());
        assertEquals(2, docs.get(0).get("additionalFields").size());
        assertEquals(
                id, call("POST", path + "/drafts", o.token, input, 201).get(0).get("id").asText());
        input.put("title", "Contenido distinto");
        call("POST", path + "/drafts", o.token, input, 409);
        assertEquals(before, call("GET", "/api/me/profile", s.token, null, 200));
        assertEquals(1, call("GET", path + "/participants", o.token, null, 200).size());
        call("POST", "/api/credentials/" + id + "/generate-document", o.token, Map.of(), 200);
        byte[] pdf =
                mvc.perform(
                                get("/api/credentials/" + id + "/document")
                                        .header("Authorization", "Bearer " + o.token))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsByteArray();
        try (var reader = new com.lowagie.text.pdf.PdfReader(pdf)) {
            String text =
                    new com.lowagie.text.pdf.parser.PdfTextExtractor(reader).getTextFromPage(1);
            assertTrue(text.contains("40 horas"));
            assertTrue(text.contains("Presencial"));
            assertEquals(1, reader.getNumberOfPages());
        }
        verify(blockchain, never()).anchor(any(), any(), any());
    }

    @Test
    void previewDoesNotPersistAndEmptyOptionalFieldsAreAccepted() throws Exception {
        var o = org();
        var s = student(o);
        var a = activity(o);
        String path = "/api/institution/activities/" + a.get("id").asText();
        long before = jdbc.queryForObject("select count(*) from credentials", Long.class);
        mvc.perform(
                        post(path + "/preview")
                                .header("Authorization", "Bearer " + o.token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        json.writeValueAsString(
                                                Map.of(
                                                        "studentId",
                                                        s.id,
                                                        "credentialType",
                                                        "DIPLOMA",
                                                        "title",
                                                        "Diploma de ensayo"))))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF));
        assertEquals(before, jdbc.queryForObject("select count(*) from credentials", Long.class));
        assertEquals(0, call("GET", path + "/participants", o.token, null, 200).size());
        var p =
                Map.of(
                        "operationKey",
                        UUID.randomUUID(),
                        "credentialType",
                        "DIPLOMA",
                        "title",
                        "Diploma de ensayo",
                        "recipients",
                        List.of(Map.of("studentId", s.id)));
        assertEquals(
                0,
                call("POST", path + "/drafts", o.token, p, 201)
                        .get(0)
                        .get("additionalFields")
                        .size());
    }

    @Test
    void foreignActivityStudentAndTemplateAreRejectedAndBatchRollsBack() throws Exception {
        var one = org();
        var two = org();
        var a = activity(one);
        var s = student(one);
        var foreign = student(two);
        String path = "/api/institution/activities/" + a.get("id").asText();
        call("GET", path, two.token, null, 404);
        call("POST", path + "/drafts", two.token, payload(foreign), 404);
        var p = payload(s);
        p.put("recipients", List.of(Map.of("studentId", s.id), Map.of("studentId", foreign.id)));
        call("POST", path + "/drafts", one.token, p, 404);
        assertEquals(
                0,
                jdbc.queryForObject(
                        "select count(*) from credentials where activity_id=?",
                        Integer.class,
                        UUID.fromString(a.get("id").asText())));
        assertEquals(
                0,
                jdbc.queryForObject(
                        "select count(*) from activity_issuance_batches where program_id=?",
                        Integer.class,
                        UUID.fromString(a.get("id").asText())));
        var model =
                call(
                        "POST",
                        "/api/institution/templates",
                        two.token,
                        Map.of(
                                "name",
                                "Modelo ajeno",
                                "credentialType",
                                "RECONOCIMIENTO",
                                "heading",
                                "Reconocimiento",
                                "bodyText",
                                "Texto",
                                "orientation",
                                "PORTRAIT"),
                        201);
        p = payload(s);
        p.put("templateVersionId", model.get("id").asText());
        call("POST", path + "/drafts", one.token, p, 404);
    }

    @Test
    void wordModelsAreVersionedPrivateAndRetainedByMaintenance() throws Exception {
        var o = org();
        var other = org();
        byte[] word = WordCertificateModel.example();
        var file = new MockMultipartFile("file", "modelo.docx", WordCertificateModel.MIME, word);
        var first =
                mvc.perform(
                                multipart("/api/institution/templates/word")
                                        .file(file)
                                        .param("name", "Modelo Word")
                                        .param("credentialType", "CERTIFICADO")
                                        .header("Authorization", "Bearer " + o.token))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse();
        var model = json.readTree(first.getContentAsString());
        String id = model.get("id").asText();
        assertEquals("DOCX", model.get("format").asText());
        assertFalse(model.has("wordObjectKey"));
        mvc.perform(
                        get("/api/institution/templates/" + id + "/word")
                                .header("Authorization", "Bearer " + o.token))
                .andExpect(status().isOk())
                .andExpect(content().bytes(word));
        mvc.perform(
                        get("/api/institution/templates/" + id + "/word")
                                .header("Authorization", "Bearer " + other.token))
                .andExpect(status().isNotFound());
        var second =
                mvc.perform(
                                multipart("/api/institution/templates/word")
                                        .file(file)
                                        .param("name", "Modelo actualizado")
                                        .param("credentialType", "CERTIFICADO")
                                        .param("previousVersionId", id)
                                        .header("Authorization", "Bearer " + o.token))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse();
        var v2 = json.readTree(second.getContentAsString());
        assertEquals(model.get("familyId"), v2.get("familyId"));
        assertEquals(2, v2.get("version").asInt());
        jdbc.update(
                "update managed_objects set safe_after=CURRENT_TIMESTAMP-interval '1' day where owner_id=?",
                UUID.fromString(id));
        context.getBean(bo.edu.uagrm.credenciales.storage.StorageMaintenance.class).cleanup();
        mvc.perform(
                        get("/api/institution/templates/" + id + "/word")
                                .header("Authorization", "Bearer " + o.token))
                .andExpect(status().isOk())
                .andExpect(content().bytes(word));
    }

    @Test
    void readonlyStaffCannotPrepareDocuments() throws Exception {
        var o = org();
        var s = student(o);
        var a = activity(o);
        var role =
                call(
                        "POST",
                        "/api/access/roles",
                        o.token,
                        Map.of("name", "Consulta", "permissions", List.of("ACADEMIC_VIEW")),
                        201);
        call(
                "POST",
                "/api/access/users",
                o.token,
                Map.of(
                        "fullName",
                        "Consulta de ensayo",
                        "email",
                        "consulta@example.test",
                        "password",
                        PASSWORD,
                        "roleIds",
                        List.of(role.get("id").asText())),
                201);
        String token =
                call(
                                "POST",
                                "/api/auth/login",
                                "",
                                Map.of(
                                        "organizationSlug",
                                        o.slug,
                                        "email",
                                        "consulta@example.test",
                                        "password",
                                        PASSWORD),
                                200)
                        .get("token")
                        .asText();
        call("GET", "/api/institution/activities", token, null, 200);
        call(
                "POST",
                "/api/institution/activities/" + a.get("id").asText() + "/drafts",
                token,
                payload(s),
                403);
    }
}
