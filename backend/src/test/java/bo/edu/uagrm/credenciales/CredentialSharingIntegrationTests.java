package bo.edu.uagrm.credenciales;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import bo.edu.uagrm.credenciales.credential.*;
import bo.edu.uagrm.credenciales.identity.*;
import bo.edu.uagrm.credenciales.platform.*;
import bo.edu.uagrm.credenciales.security.MfaCrypto;
import bo.edu.uagrm.credenciales.storage.DocumentStoragePort;
import bo.edu.uagrm.credenciales.tenant.*;

import com.fasterxml.jackson.databind.*;

import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.*;

import java.time.*;
import java.util.*;
import java.util.concurrent.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CredentialSharingIntegrationTests {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired ApplicationContext context;
    @Autowired CredentialRepository credentials;
    @Autowired StudentAccountRepository accounts;
    @Autowired TenantRepository tenants;
    @MockitoBean DocumentStoragePort storage;
    static final String PASSWORD = "SharingTest123!",
            API = "/api/me/credential-shares",
            PUBLIC = "/api/public/credential-shares";

    record Actor(String token, UUID id) {}

    record Institution(String token, UUID id) {}

    byte[] pdf;

    @BeforeEach
    void bytes() throws Exception {
        var output = new java.io.ByteArrayOutputStream();
        var doc = new com.lowagie.text.Document();
        com.lowagie.text.pdf.PdfWriter.getInstance(doc, output);
        doc.open();
        doc.add(new com.lowagie.text.Paragraph("Documento ficticio seleccionado"));
        doc.close();
        pdf = output.toByteArray();
        when(storage.load(any())).thenAnswer(i -> pdf);
    }

    JsonNode postJson(String path, String token, Object body, int code) throws Exception {
        var response =
                mvc.perform(
                                post(path)
                                        .header("Authorization", "Bearer " + token)
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(json.writeValueAsBytes(body)))
                        .andExpect(status().is(code))
                        .andReturn()
                        .getResponse();
        return response.getContentAsByteArray().length == 0
                ? json.nullNode()
                : json.readTree(response.getContentAsByteArray());
    }

    Actor student() throws Exception {
        var session =
                postJson(
                        "/api/auth/student/register",
                        "",
                        Map.of("email", UUID.randomUUID() + "@example.test", "password", PASSWORD),
                        201);
        String token = session.path("token").asText();
        var profile =
                json.readTree(
                        mvc.perform(
                                        get("/api/me/profile")
                                                .header("Authorization", "Bearer " + token))
                                .andExpect(status().isOk())
                                .andReturn()
                                .getResponse()
                                .getContentAsByteArray());
        UUID id = UUID.fromString(profile.path("id").asText());
        var account = accounts.findById(id).orElseThrow();
        account.updateProfile(
                "Titular ficticio Álvarez",
                "BO",
                "CI",
                UUID.randomUUID().toString(),
                LocalDate.of(2000, 1, 1),
                "Santa Cruz");
        accounts.saveAndFlush(account);
        return new Actor(token, id);
    }

    Institution institution() throws Exception {
        var response =
                postJson(
                        "/api/auth/register",
                        "",
                        Map.of(
                                "organizationName",
                                "Institución ficticia " + UUID.randomUUID(),
                                "organizationSlug",
                                "sharing-" + UUID.randomUUID(),
                                "institutionType",
                                "UNIVERSIDAD",
                                "email",
                                UUID.randomUUID() + "@example.test",
                                "password",
                                PASSWORD),
                        201);
        ApprovedOrganizationFixture.approve(response, context);
        return new Institution(
                response.path("token").asText(),
                UUID.fromString(response.path("tenantId").asText()));
    }

    Credential credential(Actor owner, Institution org, boolean published) {
        var row =
                new Credential(
                        tenants.findById(org.id).orElseThrow(),
                        accounts.findById(owner.id).orElseThrow(),
                        "DIPLOMA",
                        "Documento ficticio " + UUID.randomUUID());
        row.attachDocument(
                "test/" + row.getId(),
                "seleccionado.pdf",
                "application/pdf",
                HexFormat.of().formatHex(digest(pdf)));
        if (published)
            row.issue(
                    "CRED-"
                            + UUID.randomUUID()
                                    .toString()
                                    .replace("-", "")
                                    .toUpperCase(Locale.ROOT),
                    null);
        return credentials.saveAndFlush(row);
    }

    byte[] digest(byte[] bytes) {
        try {
            return java.security.MessageDigest.getInstance("SHA-256").digest(bytes);
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    JsonNode create(Actor owner, UUID... ids) throws Exception {
        return postJson(
                API,
                owner.token,
                Map.of("credentialIds", List.of(ids), "label", "Postulación ficticia"),
                201);
    }

    JsonNode view(String token, int status) throws Exception {
        return postJson(PUBLIC + "/view", "", Map.of("token", token), status);
    }

    @Test
    void fixedSelectionSpansInstitutionsWithoutProfileOrReplacementDisclosure() throws Exception {
        var owner = student();
        var first = institution();
        var second = institution();
        var a = credential(owner, first, true);
        var b = credential(owner, second, true);
        var hidden = credential(owner, first, true);
        jdbc.update(
                "update credentials set replaced_by_id=?,revocation_reason=? where id=?",
                hidden.getId(),
                "Dato privado de corrección",
                a.getId());
        var share = create(owner, b.getId(), a.getId());
        String token = share.path("token").asText();
        assertEquals(43, token.length());
        var response =
                mvc.perform(
                                post(PUBLIC + "/view")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(json.writeValueAsBytes(Map.of("token", token))))
                        .andExpect(status().isOk())
                        .andExpect(header().string("Cache-Control", "no-store"))
                        .andReturn()
                        .getResponse();
        var body = json.readTree(response.getContentAsByteArray());
        assertEquals(2, body.path("items").size());
        assertEquals(b.getId().toString(), body.path("items").get(0).path("credentialId").asText());
        Set<String> allowed =
                Set.of(
                        "credentialId",
                        "organization",
                        "institutionType",
                        "institutionLogoUrl",
                        "holderName",
                        "credentialType",
                        "title",
                        "status",
                        "issuerStatus",
                        "verificationCode",
                        "issuedAt",
                        "revokedAt",
                        "documentName",
                        "signatureRecorded",
                        "testSignature");
        body.path("items")
                .forEach(item ->
                        item.fieldNames()
                                .forEachRemaining(
                                        field -> assertTrue(allowed.contains(field), field)));
        assertFalse(response.getContentAsString().contains(hidden.getId().toString()));
        assertFalse(response.getContentAsString().contains(token));
        assertEquals(
                MfaCrypto.hash("selected-credential-share:v1:" + token),
                jdbc.queryForObject(
                        "select token_hash from credential_shares where id=?",
                        String.class,
                        UUID.fromString(share.path("id").asText())));
        credential(owner, second, true);
        assertEquals(2, view(token, 200).path("items").size());
        mvc.perform(get(API).header("Authorization", "Bearer " + owner.token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].token").doesNotExist());
        assertEquals(
                0,
                jdbc.queryForObject(
                        "select count(*) from audit_events where changes like ?",
                        Integer.class,
                        "%" + token + "%"));
    }

    @Test
    void rejectsForeignStudentsDraftsDuplicatesEmptyAndInvalidFilters() throws Exception {
        var owner = student();
        var other = student();
        var org = institution();
        var issued = credential(owner, org, true);
        var draft = credential(owner, org, false);
        var foreign = credential(other, org, true);
        for (var ids :
                List.of(
                        List.of(),
                        List.of(draft.getId()),
                        List.of(foreign.getId()),
                        List.of(issued.getId(), issued.getId())))
            postJson(API, owner.token, Map.of("credentialIds", ids), 400);
        postJson(API, org.token, Map.of("credentialIds", List.of(issued.getId())), 403);
        postJson(API, "", Map.of("credentialIds", List.of(issued.getId())), 401);
        postJson(API + "/selection", owner.token, Map.of("year", 1800), 400);
        postJson(API + "/selection", owner.token, Map.of("type", "UNKNOWN"), 400);
        assertEquals(
                0,
                postJson(
                                API + "/selection",
                                owner.token,
                                Map.of("institutionId", UUID.randomUUID()),
                                200)
                        .size());
        assertEquals(
                1,
                postJson(
                                API + "/selection",
                                owner.token,
                                Map.of(
                                        "institutionId",
                                        org.id,
                                        "type",
                                        "DIPLOMA",
                                        "year",
                                        Year.now(ZoneOffset.UTC).getValue()),
                                200)
                        .size());
    }

    @Test
    void documentsAndFileChecksAreScopedToTheExactSelection() throws Exception {
        var owner = student();
        var org = institution();
        var a = credential(owner, org, true);
        var hidden = credential(owner, org, true);
        var share = create(owner, a.getId());
        String token = share.path("token").asText();
        var response =
                mvc.perform(
                                post(PUBLIC + "/documents/" + a.getId())
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(json.writeValueAsBytes(Map.of("token", token))))
                        .andExpect(status().isOk())
                        .andExpect(header().string("Cache-Control", "no-store"))
                        .andExpect(content().contentType("application/pdf"))
                        .andReturn()
                        .getResponse();
        assertArrayEquals(pdf, response.getContentAsByteArray());
        postJson(PUBLIC + "/documents/" + hidden.getId(), "", Map.of("token", token), 404);
        mvc.perform(
                        multipart(PUBLIC + "/check-document/" + a.getId())
                                .file(
                                        new MockMultipartFile(
                                                "file", "test.pdf", "application/pdf", pdf))
                                .param("token", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hashMatches").value(true));
        mvc.perform(
                        multipart(PUBLIC + "/check-document/" + hidden.getId())
                                .file(
                                        new MockMultipartFile(
                                                "file", "test.pdf", "application/pdf", pdf))
                                .param("token", token))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/me/profile")).andExpect(status().isUnauthorized());
    }

    @Test
    void onlyOwnerCanManageAndRotationAndRevocationInvalidateOldProofs() throws Exception {
        var owner = student();
        var other = student();
        var org = institution();
        var a = credential(owner, org, true);
        var share = create(owner, a.getId());
        String id = share.path("id").asText(), token = share.path("token").asText();
        mvc.perform(get(API + "/" + id).header("Authorization", "Bearer " + other.token))
                .andExpect(status().isNotFound());
        postJson(API + "/" + id + "/rotate", other.token, Map.of(), 404);
        mvc.perform(delete(API + "/" + id).header("Authorization", "Bearer " + other.token))
                .andExpect(status().isNotFound());
        String next =
                postJson(API + "/" + id + "/rotate", owner.token, Map.of(), 200)
                        .path("token")
                        .asText();
        assertNotEquals(token, next);
        view(token, 404);
        view(next, 200);
        for (int i = 0; i < 2; i++)
            mvc.perform(delete(API + "/" + id).header("Authorization", "Bearer " + owner.token))
                    .andExpect(status().isNoContent());
        view(next, 404);
        postJson(API + "/" + id + "/rotate", owner.token, Map.of(), 409);
    }

    @Test
    void expiryAndAccountDeactivationDisableEveryAccess() throws Exception {
        var owner = student();
        var org = institution();
        var c = credential(owner, org, true);
        var expired =
                postJson(
                        API,
                        owner.token,
                        Map.of("credentialIds", List.of(c.getId()), "expiresInDays", 1),
                        201);
        UUID id = UUID.fromString(expired.path("id").asText());
        jdbc.update(
                "update credential_shares set created_at=?,expires_at=? where id=?",
                java.sql.Timestamp.from(Instant.now().minusSeconds(120)),
                java.sql.Timestamp.from(Instant.now().minusSeconds(1)),
                id);
        view(expired.path("token").asText(), 404);
        var live = create(owner, c.getId());
        String token = live.path("token").asText();
        mvc.perform(
                        delete("/api/me/security/account")
                                .header("Authorization", "Bearer " + owner.token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        json.writeValueAsBytes(
                                                Map.of("currentPassword", PASSWORD))))
                .andExpect(status().isNoContent());
        view(token, 404);
        postJson(PUBLIC + "/documents/" + c.getId(), "", Map.of("token", token), 404);
        assertEquals(
                0,
                jdbc.queryForObject(
                        "select count(*) from credential_shares where student_id=? and revoked_at is null",
                        Integer.class,
                        owner.id));
    }

    @Test
    void revocationAndIssuerSuspensionRemainVisibleWithoutExposingPrivateReason() throws Exception {
        var owner = student();
        var org = institution();
        var c = credential(owner, org, true);
        String token = create(owner, c.getId()).path("token").asText();
        c.revoke("Razón confidencial");
        credentials.saveAndFlush(c);
        var states = context.getBean(GovernanceRepository.class);
        var state = states.findById(org.id).orElseThrow();
        state.change(OrganizationStatus.SUSPENDED);
        states.saveAndFlush(state);
        var item = view(token, 200).path("items").get(0);
        assertEquals("REVOKED", item.path("status").asText());
        assertEquals("SUSPENDED", item.path("issuerStatus").asText());
        assertFalse(item.has("revocationReason"));
    }

    @Test
    void activeLimitIsSerializedAcrossConcurrentCreations() throws Exception {
        var owner = student();
        var org = institution();
        var c = credential(owner, org, true);
        for (int i = 0; i < 19; i++) create(owner, c.getId());
        try (var pool = Executors.newFixedThreadPool(2)) {
            var gate = new CountDownLatch(1);
            List<Future<Integer>> calls = new ArrayList<>();
            for (int i = 0; i < 2; i++)
                calls.add(
                        pool.submit(() -> {
                            assertTrue(gate.await(5, TimeUnit.SECONDS));
                            return mvc.perform(
                                            post(API)
                                                    .header(
                                                            "Authorization",
                                                            "Bearer " + owner.token)
                                                    .contentType(MediaType.APPLICATION_JSON)
                                                    .content(
                                                            json.writeValueAsBytes(
                                                                    Map.of(
                                                                            "credentialIds",
                                                                            List.of(c.getId())))))
                                    .andReturn()
                                    .getResponse()
                                    .getStatus();
                        }));
            gate.countDown();
            var statuses = new ArrayList<Integer>();
            for (var call : calls) statuses.add(call.get(20, TimeUnit.SECONDS));
            Collections.sort(statuses);
            assertEquals(List.of(201, 409), statuses);
        }
        assertEquals(
                20,
                jdbc.queryForObject(
                        "select count(*) from credential_shares where student_id=?",
                        Integer.class,
                        owner.id));
    }

    @Test
    void selectAllNeverSilentlyTruncatesMoreThanTwoHundredResults() throws Exception {
        var owner = student();
        var org = institution();
        for (int i = 0; i < 201; i++) credential(owner, org, true);
        postJson(API + "/selection", owner.token, Map.of(), 400);
        postJson(
                API,
                owner.token,
                Map.of("credentialIds", Collections.nCopies(201, UUID.randomUUID())),
                400);
    }

    @Test
    void postgresForeignKeysEnforceGlobalStudentOwnershipEvenOutsideTheService() throws Exception {
        try (var connection = jdbc.getDataSource().getConnection()) {
            if (!connection.getMetaData().getDatabaseProductName().equals("PostgreSQL")) return;
        }
        var owner = student();
        var other = student();
        var org = institution();
        var c = credential(owner, org, true);
        var foreign = credential(other, org, true);
        var share = create(owner, c.getId());
        UUID id = UUID.fromString(share.path("id").asText());
        assertThrows(
                org.springframework.dao.DataIntegrityViolationException.class,
                () ->
                        jdbc.update(
                                "insert into credential_share_items(share_id,student_id,credential_id,position) values(?,?,?,?)",
                                id,
                                owner.id,
                                foreign.getId(),
                                1));
        assertThrows(
                org.springframework.dao.DataIntegrityViolationException.class,
                () ->
                        jdbc.update(
                                "insert into credential_share_items(share_id,student_id,credential_id,position) values(?,?,?,?)",
                                id,
                                other.id,
                                foreign.getId(),
                                1));
    }
}
