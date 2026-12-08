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
    @Test
    void registersAcademicParticipantsBeforeIssuanceWithoutDuplicatesAndRejectsForeignStudents()
            throws Exception {
        var owner = org();
        var other = org();
        var learner = student(owner);
        var foreign = student(other);
        var activity =
                call(
                        "POST",
                        "/api/institution/activities",
                        owner.token(),
                        Map.of(
                                "operationKey",
                                UUID.randomUUID(),
                                "name",
                                "Seminario DEMO",
                                "kind",
                                "Seminario",
                                "period",
                                ""),
                        201);
        String path =
                "/api/institution/activities/" + activity.path("id").asText() + "/participants";
        long credentials = jdbc.queryForObject("select count(*) from credentials", Long.class);
        var input = Map.of("studentIds", List.of(learner.id()));
        var first = call("POST", path, owner.token(), input, 200);
        var second = call("POST", path, owner.token(), input, 200);
        assertEquals(first, second);
        assertEquals(learner.id(), first.get(0).path("studentId").asText());
        assertEquals(first, call("GET", path, owner.token(), null, 200));
        assertEquals(
                1,
                jdbc.queryForObject(
                        "select count(*) from academic_records where tenant_id=? and program_id=?",
                        Integer.class,
                        UUID.fromString(owner.id()),
                        UUID.fromString(activity.path("id").asText())));
        assertEquals(
                credentials, jdbc.queryForObject("select count(*) from credentials", Long.class));
        call("POST", path, other.token(), input, 404);
        call("POST", path, learner.token(), input, 403);
        call(
                "POST",
                path,
                owner.token(),
                Map.of("studentIds", List.of(learner.id(), learner.id())),
                400);
        mvc.perform(
                        post(path)
                                .header("Authorization", "Bearer " + owner.token())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        json.writeValueAsBytes(
                                                Map.of("studentIds", List.of(foreign.id())))))
                .andExpect(status().is4xxClientError());
        assertEquals(first, call("GET", path, owner.token(), null, 200));
    }

    @MockitoBean bo.edu.uagrm.credenciales.template.CertificateAssistantClient assistant;
    @MockitoBean bo.edu.uagrm.credenciales.template.WordPdfConverter converter;

    @Test
    void importsOrdinaryWordWithExplicitZonesWithoutDisclosingStudentOrCrossingTenants()
            throws Exception {
        var owner = org();
        var other = org();
        var learner = student(owner);
        var source = bo.edu.uagrm.credenciales.template.WordImportFixtures.rawWord();
        String path = "/api/institution/templates/assistant/word";
        var file =
                new MockMultipartFile(
                        "file", "modelo original.docx", WordCertificateModel.MIME, source);
        long credentials = jdbc.queryForObject("select count(*) from credentials", Long.class);
        mvc.perform(
                        multipart(path + "/inspect")
                                .file(file)
                                .header("Authorization", "Bearer " + learner.token()))
                .andExpect(status().isForbidden());
        var inspection =
                json.readTree(
                        mvc.perform(
                                        multipart(path + "/inspect")
                                                .file(file)
                                                .header("Authorization", "Bearer " + owner.token()))
                                .andExpect(status().isOk())
                                .andReturn()
                                .getResponse()
                                .getContentAsByteArray());
        assertEquals("LANDSCAPE", inspection.path("orientation").asText());
        verify(assistant, never()).suggest(anyMap());
        var input = new LinkedHashMap<String, Object>();
        input.put("credentialType", "CERTIFICADO");
        input.put(
                "instructions",
                "Adapta la redacción para un taller de programación, sin inventar horas.");
        input.put("selection", bo.edu.uagrm.credenciales.template.WordImportFixtures.selection());
        input.put("preserveFormat", true);
        input.put("useSelectedText", false);
        when(assistant.suggest(anyMap()))
                .thenReturn(bo.edu.uagrm.credenciales.template.WordImportFixtures.plan());
        when(converter.convert(any())).thenReturn(finishedPdf("Muestra de adaptación sin validez"));
        var proposal =
                json.readTree(
                        mvc.perform(
                                        multipart(path + "/suggest")
                                                .file(file)
                                                .file(
                                                        new MockMultipartFile(
                                                                "request",
                                                                "",
                                                                "application/json",
                                                                json.writeValueAsBytes(input)))
                                                .header("Authorization", "Bearer " + owner.token()))
                                .andExpect(status().isOk())
                                .andReturn()
                                .getResponse()
                                .getContentAsByteArray());
        var payload = org.mockito.ArgumentCaptor.forClass(Map.class);
        verify(assistant).suggest(payload.capture());
        var serialized = json.writeValueAsString(payload.getValue());
        assertFalse(serialized.contains("María"));
        assertFalse(serialized.contains("muestra@"));
        assertFalse(serialized.contains("bodyText"));
        assertEquals("LANDSCAPE", proposal.path("draft").path("orientation").asText());
        assertEquals(
                0,
                jdbc.queryForObject(
                        "select count(*) from document_templates where tenant_id=?",
                        Integer.class,
                        UUID.fromString(owner.id())));
        var request =
                new MockMultipartFile(
                        "request", "", "application/json", json.writeValueAsBytes(proposal));
        mvc.perform(
                        multipart(path + "/preview")
                                .file(file)
                                .file(request)
                                .header("Authorization", "Bearer " + other.token()))
                .andExpect(status().isConflict());
        var changed =
                new MockMultipartFile(
                        "file",
                        "changed.docx",
                        WordCertificateModel.MIME,
                        WordCertificateModel.example());
        mvc.perform(
                        multipart(path + "/preview")
                                .file(changed)
                                .file(request)
                                .header("Authorization", "Bearer " + owner.token()))
                .andExpect(status().isConflict());
        mvc.perform(
                        multipart(path + "/preview")
                                .file(file)
                                .file(request)
                                .header("Authorization", "Bearer " + owner.token()))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/pdf"))
                .andExpect(
                        header().string(
                                        "Cache-Control",
                                        org.hamcrest.Matchers.containsString("no-store")));
        assertEquals(
                0,
                jdbc.queryForObject(
                        "select count(*) from document_templates where tenant_id=?",
                        Integer.class,
                        UUID.fromString(owner.id())));
        var saved =
                json.readTree(
                        mvc.perform(
                                        multipart(path + "/save")
                                                .file(file)
                                                .file(request)
                                                .header("Authorization", "Bearer " + owner.token()))
                                .andExpect(status().isCreated())
                                .andReturn()
                                .getResponse()
                                .getContentAsByteArray());
        assertEquals("DOCX", saved.path("format").asText());
        var adapted =
                mvc.perform(
                                get("/api/institution/templates/"
                                                + saved.path("id").asText()
                                                + "/word")
                                        .header("Authorization", "Bearer " + owner.token()))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsByteArray();
        WordCertificateModel.validate(adapted);
        assertEquals(
                credentials, jdbc.queryForObject("select count(*) from credentials", Long.class));
        mvc.perform(
                        get("/api/institution/templates/" + saved.path("id").asText() + "/word")
                                .header("Authorization", "Bearer " + other.token()))
                .andExpect(status().isNotFound());
        input.put("useSelectedText", true);
        mvc.perform(
                        multipart(path + "/suggest")
                                .file(file)
                                .file(
                                        new MockMultipartFile(
                                                "request",
                                                "",
                                                "application/json",
                                                json.writeValueAsBytes(input)))
                                .header("Authorization", "Bearer " + owner.token()))
                .andExpect(status().isOk());
        verify(assistant, times(2)).suggest(payload.capture());
        serialized = json.writeValueAsString(payload.getValue());
        assertTrue(serialized.contains("bodyText"));
        assertFalse(serialized.contains("María Pérez de Ejemplo"));
        assertFalse(serialized.contains("muestra@ejemplo.test"));
        assertFalse(serialized.contains("123456789"));
        input.put(
                "selection",
                new bo.edu.uagrm.credenciales.template.WordImportDesigner.Selection(
                        1, 1, 3, null, null));
        mvc.perform(
                        multipart(path + "/suggest")
                                .file(file)
                                .file(
                                        new MockMultipartFile(
                                                "request",
                                                "",
                                                "application/json",
                                                json.writeValueAsBytes(input)))
                                .header("Authorization", "Bearer " + owner.token()))
                .andExpect(status().isBadRequest());
        verify(assistant, times(2)).suggest(anyMap());
    }

    @Test
    void assistantCreatesReviewedVersionsAndChecksInstitutionOwnership() throws Exception {
        var owner = org();
        var other = org();
        when(assistant.suggest(anyMap()))
                .thenReturn(
                        new bo.edu.uagrm.credenciales.template.CertificateAssistantClient.Plan(
                                "Modelo institucional",
                                "Certificado de participación",
                                "Por su participación en {{programName}}, correspondiente a"
                                        + " {{documentTitle}}.",
                                "LANDSCAPE",
                                "SERIF"));
        when(converter.convert(any())).thenReturn(finishedPdf("Muestra ficticia de conversión"));
        String path = "/api/institution/templates/assistant";
        var input =
                Map.of("credentialType", "CERTIFICADO", "instructions", "Modelo académico formal");
        var proposal = call("POST", path + "/suggest", owner.token(), input, 200);
        assertTrue(proposal.get("sourceId").isNull());
        assertEquals(
                0,
                jdbc.queryForObject(
                        "select count(*) from document_templates where tenant_id=?",
                        Integer.class,
                        UUID.fromString(owner.id())));
        mvc.perform(
                        post(path + "/preview")
                                .header("Authorization", "Bearer " + owner.token())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(json.writeValueAsBytes(proposal)))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/pdf"));
        var saved = call("POST", path + "/save", owner.token(), proposal, 201);
        assertEquals("DOCX", saved.get("format").asText());
        assertEquals("LANDSCAPE", saved.get("orientation").asText());
        var source =
                mvc.perform(
                                get("/api/institution/templates/"
                                                + saved.get("id").asText()
                                                + "/word")
                                        .header("Authorization", "Bearer " + owner.token()))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsByteArray();
        WordCertificateModel.validate(source);
        var adapted =
                call(
                        "POST",
                        path + "/suggest",
                        owner.token(),
                        Map.of(
                                "sourceId",
                                saved.get("id").asText(),
                                "credentialType",
                                "CERTIFICADO",
                                "instructions",
                                "Conserva el modelo y actualiza su redacción"),
                        200);
        var next = call("POST", path + "/save", owner.token(), adapted, 201);
        assertEquals(2, next.get("version").asInt());
        assertEquals(saved.get("familyId"), next.get("familyId"));
        mvc.perform(
                        get("/api/institution/templates/" + saved.get("id").asText() + "/word")
                                .header("Authorization", "Bearer " + owner.token()))
                .andExpect(content().bytes(source));
        call(
                "POST",
                path + "/suggest",
                other.token(),
                Map.of(
                        "sourceId",
                        saved.get("id").asText(),
                        "credentialType",
                        "CERTIFICADO",
                        "instructions",
                        "No pertenece a esta organización"),
                404);
        call("POST", path + "/save", other.token(), proposal, 409);
        assertEquals(
                0,
                jdbc.queryForObject(
                        "select count(*) from credentials where tenant_id=?",
                        Integer.class,
                        UUID.fromString(owner.id())));
        var captor = org.mockito.ArgumentCaptor.forClass(Map.class);
        verify(assistant, times(2)).suggest(captor.capture());
        for (var payload : captor.getAllValues()) {
            assertFalse(payload.containsKey("studentName"));
            assertFalse(payload.containsKey("word"));
            assertEquals(
                    "Institución de ensayo", ((Map<?, ?>) payload.get("institution")).get("name"));
        }
        var bad = (com.fasterxml.jackson.databind.node.ObjectNode) proposal.deepCopy();
        bad.put("bodyText", "<script>Texto {{programName}}</script>");
        call("POST", path + "/save", owner.token(), bad, 400);
        jdbc.update(
                "update tenants set primary_color='#112233' where id=?",
                UUID.fromString(owner.id()));
        call("POST", path + "/save", owner.token(), proposal, 409);
    }

    @Test
    void assistantDoesNotGrantStudentAccountsInstitutionalPrivileges() throws Exception {
        var owner = org();
        var student = student(owner);
        call("GET", "/api/institution/templates/assistant/status", student.token(), null, 403);
        call(
                "POST",
                "/api/institution/templates/assistant/suggest",
                student.token(),
                Map.of("credentialType", "CERTIFICADO", "instructions", "Modelo formal de ensayo"),
                403);
        verifyNoInteractions(assistant);
    }

    byte[] finishedPdf(String text) throws Exception {
        var out = new java.io.ByteArrayOutputStream();
        var doc = new com.lowagie.text.Document();
        com.lowagie.text.pdf.PdfWriter.getInstance(doc, out);
        doc.open();
        doc.add(new com.lowagie.text.Paragraph(text));
        doc.close();
        return out.toByteArray();
    }

    @Test
    void individualFinishedPdfsStayWithTheirRecipientsAndCannotBeRegenerated() throws Exception {
        var owner = org();
        var other = org();
        var first = student(owner);
        var second = student(owner);
        var activity = activity(owner);
        var input =
                Map.of(
                        "operationKey",
                        UUID.randomUUID(),
                        "credentialType",
                        "CERTIFICADO",
                        "title",
                        "Curso de ensayo",
                        "deliveryMode",
                        "ATTACHED",
                        "recipients",
                        List.of(Map.of("studentId", first.id()), Map.of("studentId", second.id())));
        String path = "/api/institution/activities/" + activity.get("id").asText();
        var prepared = call("POST", path + "/drafts", owner.token(), input, 201);
        var again = call("POST", path + "/drafts", owner.token(), input, 201);
        assertEquals(2, again.size());
        Map<String, String> ids = new HashMap<>();
        for (var row : prepared) {
            assertEquals("ATTACHED", row.get("deliveryMode").asText());
            ids.put(row.get("studentId").asText(), row.get("id").asText());
        }
        byte[] one = finishedPdf("Certificado original del primer estudiante"),
                two = finishedPdf("Certificado original del segundo estudiante");
        for (var entry : Map.of(first.id(), one, second.id(), two).entrySet()) {
            String id = ids.get(entry.getKey());
            var file =
                    new MockMultipartFile(
                            "file", "certificado.pdf", "application/pdf", entry.getValue());
            mvc.perform(
                            multipart("/api/credentials/" + id + "/document")
                                    .file(file)
                                    .header("Authorization", "Bearer " + owner.token()))
                    .andExpect(status().isOk());
            mvc.perform(
                            get("/api/credentials/" + id + "/document")
                                    .header("Authorization", "Bearer " + owner.token()))
                    .andExpect(status().isOk())
                    .andExpect(content().bytes(entry.getValue()));
            call(
                    "POST",
                    "/api/credentials/" + id + "/generate-document",
                    owner.token(),
                    Map.of(),
                    400);
            mvc.perform(
                            multipart("/api/credentials/" + id + "/document")
                                    .file(file)
                                    .header("Authorization", "Bearer " + other.token()))
                    .andExpect(status().isBadRequest());
        }
        String firstId = ids.get(first.id());
        int stored = blobs.size();
        mvc.perform(
                        multipart("/api/credentials/" + firstId + "/document")
                                .file(
                                        new MockMultipartFile(
                                                "file", "certificado.pdf", "application/pdf", one))
                                .header("Authorization", "Bearer " + owner.token()))
                .andExpect(status().isOk());
        assertEquals(stored, blobs.size());
        mvc.perform(
                        multipart("/api/credentials/" + firstId + "/document")
                                .file(
                                        new MockMultipartFile(
                                                "file",
                                                "falso.pdf",
                                                "application/pdf",
                                                "<html>no es PDF</html>".getBytes()))
                                .header("Authorization", "Bearer " + owner.token()))
                .andExpect(status().isBadRequest());
        var issued =
                call(
                        "PATCH",
                        "/api/credentials/" + firstId + "/issue",
                        owner.token(),
                        Map.of(),
                        200);
        assertEquals("ISSUED", issued.get("status").asText());
        mvc.perform(
                        get("/api/credentials/" + firstId + "/document")
                                .header("Authorization", "Bearer " + owner.token()))
                .andExpect(status().isOk())
                .andExpect(content().bytes(one));
        mvc.perform(
                        multipart("/api/credentials/" + firstId + "/document")
                                .file(
                                        new MockMultipartFile(
                                                "file", "cambio.pdf", "application/pdf", two))
                                .header("Authorization", "Bearer " + owner.token()))
                .andExpect(status().isBadRequest());
        assertEquals(
                "ATTACHED",
                call("GET", path, owner.token(), null, 200)
                        .get("document")
                        .get("deliveryMode")
                        .asText());
        assertEquals(
                2,
                jdbc.queryForObject(
                        "select count(*) from credentials where activity_id=?",
                        Integer.class,
                        UUID.fromString(activity.get("id").asText())));
    }

    @Test
    void finishedPdfsRejectTemplateAndGenerationFields() throws Exception {
        var owner = org();
        var student = student(owner);
        var activity = activity(owner);
        var body =
                new HashMap<String, Object>(
                        Map.of(
                                "operationKey",
                                UUID.randomUUID(),
                                "credentialType",
                                "DIPLOMA",
                                "title",
                                "Diploma",
                                "deliveryMode",
                                "ATTACHED",
                                "recipients",
                                List.of(Map.of("studentId", student.id()))));
        body.put("commonFields", List.of(Map.of("label", "Dato", "value", "No debe imprimirse")));
        String path = "/api/institution/activities/" + activity.get("id").asText() + "/drafts";
        call("POST", path, owner.token(), body, 400);
        body.remove("commonFields");
        body.put("templateVersionId", UUID.randomUUID());
        call("POST", path, owner.token(), body, 400);
    }

    @Test
    void generatedBatchRetainsTheLegacyIdempotencyFingerprint() throws Exception {
        var owner = org();
        var student = student(owner);
        var activity = activity(owner);
        var key = UUID.randomUUID();
        var old = json.createObjectNode();
        old.put("operationKey", key.toString());
        old.put("credentialType", "CERTIFICADO");
        old.put("title", "Curso");
        old.putNull("templateVersionId");
        old.set("commonFields", json.createArrayNode());
        var recipients = json.createArrayNode();
        var recipient = json.createObjectNode().put("studentId", student.id());
        recipient.set("fields", json.createArrayNode());
        recipients.add(recipient);
        old.set("recipients", recipients);
        call(
                "POST",
                "/api/institution/activities/" + activity.get("id").asText() + "/drafts",
                owner.token(),
                old,
                201);
        String expected =
                HexFormat.of()
                        .formatHex(
                                java.security.MessageDigest.getInstance("SHA-256")
                                        .digest(json.writeValueAsBytes(old)));
        assertEquals(
                expected,
                jdbc.queryForObject(
                        "select payload_hash from activity_issuance_batches where tenant_id=? and"
                                + " operation_key=?",
                        String.class,
                        UUID.fromString(owner.id()),
                        key));
    }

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
                "update managed_objects set safe_after=CURRENT_TIMESTAMP-interval '1' day where"
                        + " owner_id=?",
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
