package bo.edu.uagrm.credenciales.security;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import bo.edu.uagrm.credenciales.tenant.*;
import bo.edu.uagrm.credenciales.user.*;

import com.fasterxml.jackson.databind.*;

import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.*;
import java.util.*;
import java.util.concurrent.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PlatformAdminIntegrationTests {
    static final String ADMIN = "/api/platform/security/administrators",
            PUBLIC = "/api/auth/platform-invitations";
    static final String PASSWORD = "InvitationTest123!";
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired AppUserRepository users;
    @Autowired PasswordEncoder passwords;
    @Autowired JwtService jwt;
    @Autowired MfaTotp totp;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformAccessControlRepository control;
    @Autowired TenantRepository tenants;
    @MockitoBean Clock clock;
    Instant now;

    record Root(UUID id, String email, String token, String secret) {}

    @BeforeEach
    void initialize() {
        now = Instant.now();
        when(clock.instant()).thenReturn(now);
        if (!control.existsById(1)) {
            var row = new PlatformAccessControl();
            row.id = 1;
            control.saveAndFlush(row);
        }
    }

    void tick() {
        now = now.plusSeconds(30);
        when(clock.instant()).thenReturn(now);
    }

    String otp(String secret) {
        return totp.code(MfaTotp.decode(secret), totp.counter(), 6);
    }

    JsonNode send(String path, String token, Object body, int expected) throws Exception {
        var response =
                mvc.perform(
                                post(path)
                                        .header(
                                                "Authorization",
                                                token == null ? "" : "Bearer " + token)
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(json.writeValueAsBytes(body)))
                        .andExpect(status().is(expected))
                        .andReturn()
                        .getResponse();
        if (expected == 200) assertTrue(response.getHeader("Cache-Control").contains("no-store"));
        return response.getContentAsString().isBlank()
                ? json.nullNode()
                : json.readTree(response.getContentAsString());
    }

    Root root(boolean enroll) throws Exception {
        var user =
                users.saveAndFlush(
                        new AppUser(
                                null,
                                UUID.randomUUID() + "@admin.test",
                                passwords.encode(PASSWORD),
                                UserRole.SUPER_ADMIN));
        String token = jwt.create(UserPrincipal.from(user));
        if (!enroll) return new Root(user.getId(), user.getEmail(), token, null);
        String secret =
                send("/api/security/mfa/setup", token, Map.of("password", PASSWORD), 200)
                        .path("secret")
                        .asText();
        var done = send("/api/security/mfa/confirm", token, Map.of("code", otp(secret)), 200);
        tick();
        return new Root(
                user.getId(), user.getEmail(), done.path("session").path("token").asText(), secret);
    }

    Map<String, Object> authorization(Root root) {
        return new HashMap<>(Map.of("password", PASSWORD, "code", otp(root.secret)));
    }

    JsonNode invite(Root root, String email) throws Exception {
        var body = authorization(root);
        body.put("name", "Persona invitada");
        body.put("email", email);
        body.put("identityConfirmed", true);
        var result = send(ADMIN + "/invitations", root.token, body, 200);
        tick();
        return result;
    }

    Map<String, Object> proof(JsonNode ticket) {
        return new HashMap<>(
                Map.of(
                        "id",
                        ticket.path("id").asText(),
                        "activationToken",
                        ticket.path("activationToken").asText()));
    }

    JsonNode setup(JsonNode ticket) throws Exception {
        var body = proof(ticket);
        body.put("password", PASSWORD);
        return send(PUBLIC + "/setup", null, body, 200);
    }

    JsonNode activate(JsonNode ticket) throws Exception {
        var prepared = setup(ticket);
        var body = proof(ticket);
        body.put("password", PASSWORD);
        body.put("code", otp(prepared.path("secret").asText()));
        return send(PUBLIC + "/confirm", null, body, 200);
    }

    UUID owner(JsonNode ticket) {
        return jdbc.queryForObject(
                "select user_id from platform_admin_invitations where id=?",
                UUID.class,
                UUID.fromString(ticket.path("id").asText()));
    }

    void access(String token, int expected) throws Exception {
        mvc.perform(get("/api/access/me").header("Authorization", "Bearer " + token))
                .andExpect(status().is(expected));
    }

    @Test
    void invitationRequiresMfaSessionPasswordFreshTotpAndIdentityAttestation() throws Exception {
        var plain = root(false);
        var body =
                new HashMap<String, Object>(
                        Map.of(
                                "name",
                                "Persona invitada",
                                "email",
                                UUID.randomUUID() + "@invite.test",
                                "password",
                                PASSWORD,
                                "code",
                                "123456",
                                "identityConfirmed",
                                true));
        send(ADMIN + "/invitations", plain.token, body, 403);
        var actor = root(true);
        body.put("code", otp(actor.secret));
        body.put("password", "incorrect");
        var failure = send(ADMIN + "/invitations", actor.token, body, 401);
        assertFalse(failure.has("code"));
        access(actor.token, 200);
        body.put("password", PASSWORD);
        body.put("identityConfirmed", false);
        send(ADMIN + "/invitations", actor.token, body, 400);
        body.put("identityConfirmed", true);
        send(ADMIN + "/invitations", actor.token, body, 200);
        body.put("email", UUID.randomUUID() + "@invite.test");
        send(ADMIN + "/invitations", actor.token, body, 401);
    }

    @Test
    void accountIsInactiveUntilOwnerChoosesPasswordAndConfirmsMfaAndTicketIsSingleUse()
            throws Exception {
        var actor = root(true);
        String email = UUID.randomUUID() + "@invite.test";
        var ticket = invite(actor, email);
        UUID owner = owner(ticket);
        assertFalse(users.findById(owner).orElseThrow().isActive());
        String hash =
                jdbc.queryForObject(
                        "select token_hash from platform_admin_invitations where user_id=?",
                        String.class,
                        owner);
        assertEquals(64, hash.length());
        assertNotEquals(hash, ticket.path("activationToken").asText());
        send("/api/auth/platform/login", null, Map.of("email", email, "password", PASSWORD), 401);
        var done = activate(ticket);
        assertEquals(10, done.path("recoveryCodes").size());
        assertTrue(users.findById(owner).orElseThrow().isActive());
        access(done.path("session").path("token").asText(), 200);
        send(
                PUBLIC + "/setup",
                null,
                new HashMap<>(
                        Map.of(
                                "id",
                                ticket.path("id").asText(),
                                "activationToken",
                                ticket.path("activationToken").asText(),
                                "password",
                                PASSWORD)),
                401);
        var response =
                mvc.perform(
                                get(ADMIN)
                                        .param("size", "50")
                                        .header("Authorization", "Bearer " + actor.token))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        assertFalse(response.contains(ticket.path("activationToken").asText()));
        String audits =
                jdbc.queryForList(
                                "select action,changes from audit_events where resource_id=?",
                                owner)
                        .toString();
        assertTrue(audits.contains("PLATFORM_ADMIN_ACTIVATED"));
        assertFalse(audits.contains(ticket.path("activationToken").asText()));
        assertFalse(
                new PlatformAdminService.Ticket(UUID.randomUUID(), "private", email, now)
                        .toString()
                        .contains("private"));
    }

    @Test
    void fiveFailuresRevokeEvenAcrossNewPreparations() throws Exception {
        var ticket = invite(root(true), UUID.randomUUID() + "@invite.test");
        setup(ticket);
        var body = proof(ticket);
        body.put("password", PASSWORD);
        body.put("code", "invalid");
        for (int i = 0; i < 4; i++) send(PUBLIC + "/confirm", null, body, 401);
        setup(ticket);
        send(PUBLIC + "/confirm", null, body, 401);
        assertEquals(
                "REVOKED",
                send(PUBLIC + "/inspect", null, proof(ticket), 200).path("status").asText());
        assertFalse(users.findById(owner(ticket)).orElseThrow().isActive());
        assertNull(
                jdbc.queryForObject(
                        "select pending_secret from user_mfa where user_id=?",
                        String.class,
                        owner(ticket)));
        var prepare = proof(ticket);
        prepare.put("password", PASSWORD);
        send(PUBLIC + "/setup", null, prepare, 401);
    }

    @Test
    void renewalInvalidatesPreviousTicketAndCannotReplaceActivatedAccount() throws Exception {
        var actor = root(true);
        String email = UUID.randomUUID() + "@invite.test";
        var first = invite(actor, email);
        setup(first);
        var second = invite(actor, email);
        assertEquals(first.path("id"), second.path("id"));
        send(PUBLIC + "/inspect", null, proof(first), 401);
        activate(second);
        var body = authorization(actor);
        body.putAll(Map.of("name", "Otra persona", "email", email, "identityConfirmed", true));
        send(ADMIN + "/invitations", actor.token, body, 409);
    }

    @Test
    void onlyGlobalRootCanManageAndCannotDisableSelfOrEnablePendingInvitation() throws Exception {
        var actor = root(true);
        var ticket = invite(actor, UUID.randomUUID() + "@invite.test");
        var body = authorization(actor);
        body.put("active", true);
        send(ADMIN + "/" + owner(ticket) + "/status", actor.token, body, 409);
        body.put("active", false);
        send(ADMIN + "/" + actor.id + "/status", actor.token, body, 403);
        body.remove("active");
        send(ADMIN + "/" + owner(ticket) + "/status", actor.token, body, 400);
        mvc.perform(get(ADMIN)).andExpect(status().isUnauthorized());
        var student =
                send(
                        "/api/auth/student/register",
                        null,
                        Map.of("email", UUID.randomUUID() + "@student.test", "password", PASSWORD),
                        201);
        mvc.perform(get(ADMIN).header("Authorization", "Bearer " + student.path("token").asText()))
                .andExpect(status().isForbidden());
    }

    @Test
    void disablingRevokesSessionsAndReenablingRequiresFreshAuthentication() throws Exception {
        var actor = root(true);
        var ticket = invite(actor, UUID.randomUUID() + "@invite.test");
        var done = activate(ticket);
        String token = done.path("session").path("token").asText();
        var body = authorization(actor);
        body.put("active", false);
        send(ADMIN + "/" + owner(ticket) + "/status", actor.token, body, 204);
        access(token, 401);
        tick();
        body = authorization(actor);
        body.put("active", true);
        send(ADMIN + "/" + owner(ticket) + "/status", actor.token, body, 204);
        assertTrue(users.findById(owner(ticket)).orElseThrow().isActive());
        access(token, 401);
    }

    @Test
    void revokedExpiredAndInvalidTicketsNeverRevealAccount() throws Exception {
        var actor = root(true);
        var ticket = invite(actor, UUID.randomUUID() + "@invite.test");
        var wrong = proof(ticket);
        wrong.put("activationToken", "A".repeat(43));
        var error = send(PUBLIC + "/inspect", null, wrong, 401);
        assertFalse(error.has("email"));
        send(
                ADMIN + "/invitations/" + ticket.path("id").asText() + "/revoke",
                actor.token,
                authorization(actor),
                204);
        assertEquals(
                "REVOKED",
                send(PUBLIC + "/inspect", null, proof(ticket), 200).path("status").asText());
        tick();
        var expiring = invite(actor, UUID.randomUUID() + "@invite.test");
        now = now.plus(Duration.ofHours(25));
        when(clock.instant()).thenReturn(now);
        assertEquals(
                "EXPIRED",
                send(PUBLIC + "/inspect", null, proof(expiring), 200).path("status").asText());
        var body = proof(expiring);
        body.put("password", PASSWORD);
        send(PUBLIC + "/setup", null, body, 401);
    }

    @Test
    void tenantAccountsAreNotPromotedAndTenantCannotAccessGlobalInventory() throws Exception {
        var tenant =
                tenants.saveAndFlush(
                        new Tenant(
                                "Institución de prueba",
                                "invite-" + UUID.randomUUID(),
                                InstitutionType.UNIVERSIDAD));
        String email = UUID.randomUUID() + "@organization.test";
        var worker =
                users.saveAndFlush(
                        new AppUser(
                                tenant, email, passwords.encode(PASSWORD), UserRole.TENANT_ADMIN));
        String token = jwt.create(new UserPrincipal(worker.getId(),tenant.getId(),email,worker.getPasswordHash(),UserRole.TENANT_ADMIN,true));
        mvc.perform(get(ADMIN).header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
        mvc.perform(
                        get("/api/platform/operations/readiness")
                                .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
        var ticket = invite(root(true), email);
        assertNotEquals(worker.getId(), owner(ticket));
        assertEquals(UserRole.TENANT_ADMIN, users.findById(worker.getId()).orElseThrow().getRole());
        assertEquals(
                tenant.getId(), users.findById(worker.getId()).orElseThrow().getTenant().getId());
    }

    @Test
    void readinessExposesOnlyAggregatesAndNeverClaimsExternalActivation() throws Exception {
        var actor = root(false);
        String response =
                mvc.perform(
                                get("/api/platform/operations/readiness")
                                        .header("Authorization", "Bearer " + actor.token))
                        .andExpect(status().isOk())
                        .andExpect(
                                header().string(
                                                "Cache-Control",
                                                org.hamcrest.Matchers.containsString("no-store")))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        var report = json.readTree(response);
        assertTrue(report.path("checks").size() >= 8);
        assertTrue(response.contains("EXTERNAL_PENDING"));
        assertFalse(response.contains(PASSWORD));
        assertFalse(response.contains(actor.email));
        assertFalse(response.contains("localhost"));
        assertFalse(response.contains("smtp.gmail.com"));
    }

    @Test
    void threeMfaAccountsAreConfiguredButDoNotCertifyIndependentHumanReview() throws Exception {
        var actor=root(true);root(true);root(true);
        var response=mvc.perform(get("/api/platform/operations/readiness").header("Authorization","Bearer "+actor.token)).andExpect(status().isOk()).andReturn().getResponse();
        var report=json.readTree(response.getContentAsByteArray());
        assertTrue(report.path("eligibleReviewers").asLong()>=3);
        JsonNode reviewers=null;
        for(var check:report.path("checks"))if(check.path("id").asText().equals("reviewers"))reviewers=check;
        assertNotNull(reviewers);assertEquals("CONFIGURED",reviewers.path("state").asText());
        assertTrue(reviewers.path("detail").asText().contains("personas distintas"));
    }

    @Test
    void simultaneousActivationSucceedsOnlyOnce() throws Exception {
        var ticket = invite(root(true), UUID.randomUUID() + "@invite.test");
        var prepared = setup(ticket);
        var body = proof(ticket);
        body.put("password", PASSWORD);
        body.put("code", otp(prepared.path("secret").asText()));
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            Callable<Integer> task =
                    () -> {
                        start.await();
                        return mvc.perform(
                                        post(PUBLIC + "/confirm")
                                                .contentType(MediaType.APPLICATION_JSON)
                                                .content(json.writeValueAsBytes(body)))
                                .andReturn()
                                .getResponse()
                                .getStatus();
                    };
            var a = pool.submit(task);
            var b = pool.submit(task);
            start.countDown();
            var statuses =
                    new ArrayList<>(
                            List.of(a.get(20, TimeUnit.SECONDS), b.get(20, TimeUnit.SECONDS)));
            Collections.sort(statuses);
            assertEquals(List.of(200, 401), statuses);
            assertEquals(
                    10,
                    jdbc.queryForObject(
                            "select count(*) from mfa_recovery_codes where user_id=?",
                            Integer.class,
                            owner(ticket)));
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void simultaneousCreationCannotReplayActorTotpOrCreateDuplicateGlobalUser() throws Exception {
        var actor = root(true);
        String email = UUID.randomUUID() + "@invite.test";
        var body = authorization(actor);
        body.putAll(Map.of("name", "Persona invitada", "email", email, "identityConfirmed", true));
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            Callable<Integer> task =
                    () -> {
                        start.await();
                        return mvc.perform(
                                        post(ADMIN + "/invitations")
                                                .header("Authorization", "Bearer " + actor.token)
                                                .contentType(MediaType.APPLICATION_JSON)
                                                .content(json.writeValueAsBytes(body)))
                                .andReturn()
                                .getResponse()
                                .getStatus();
                    };
            var a = pool.submit(task);
            var b = pool.submit(task);
            start.countDown();
            var statuses =
                    new ArrayList<>(
                            List.of(a.get(20, TimeUnit.SECONDS), b.get(20, TimeUnit.SECONDS)));
            Collections.sort(statuses);
            assertEquals(List.of(200, 401), statuses);
            assertEquals(
                    1,
                    jdbc.queryForObject(
                            "select count(*) from app_users where tenant_id is null and email=?",
                            Integer.class,
                            email));
        } finally {
            pool.shutdownNow();
        }
    }
}
