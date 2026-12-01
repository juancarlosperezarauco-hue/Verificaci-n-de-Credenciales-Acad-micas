package bo.edu.uagrm.credenciales;

import bo.edu.uagrm.credenciales.security.*;
import bo.edu.uagrm.credenciales.user.*;
import com.fasterxml.jackson.databind.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest @AutoConfigureMockMvc @ActiveProfiles("test")
class MfaAccountRecoveryIntegrationTests {
    private static final String API="/api/auth/mfa/account-recovery",ADMIN="/api/platform/security/mfa-account-recovery";
    private static final String PASSWORD="AssistedMfaTest123!";
    @Autowired MockMvc mvc;@Autowired ObjectMapper json;@Autowired AppUserRepository users;
    @Autowired PasswordEncoder passwords;@Autowired JwtService jwt;@Autowired MfaTotp totp;@Autowired JdbcTemplate jdbc;
    @Autowired MfaAccountRecoveryService service;
    @MockitoBean Clock clock;
    Instant now;
    record Account(UUID id,String email,String token,String secret,List<String> codes){}
    @BeforeEach void clock(){now=Instant.now();when(clock.instant()).thenReturn(now);}

    JsonNode post(String url,String token,Object body,int statusCode)throws Exception{
        var response=mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(url)
                .header("Authorization",token==null?"":"Bearer "+token).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body))).andExpect(status().is(statusCode)).andReturn().getResponse();
        if(statusCode==200)assertTrue(response.getHeader("Cache-Control").contains("no-store"));
        return response.getContentAsString().isBlank()?json.nullNode():json.readTree(response.getContentAsString());
    }
    Account root(boolean enroll)throws Exception{
        var u=users.saveAndFlush(new AppUser(null,UUID.randomUUID()+"@mfa-review.test",passwords.encode(PASSWORD),UserRole.SUPER_ADMIN));
        String token=jwt.create(UserPrincipal.from(u));
        if(!enroll)return new Account(u.getId(),u.getEmail(),token,null,List.of());
        var setup=post("/api/security/mfa/setup",token,Map.of("password",PASSWORD),200);
        String secret=setup.path("secret").asText();
        var result=post("/api/security/mfa/confirm",token,Map.of("code",otp(secret)),200);
        var codes=new ArrayList<String>();result.path("recoveryCodes").forEach(c->codes.add(c.asText()));
        return new Account(u.getId(),u.getEmail(),result.path("session").path("token").asText(),secret,codes);
    }
    String otp(String secret){return totp.code(MfaTotp.decode(secret),totp.counter(),6);}
    String challenge(Account a)throws Exception{return post("/api/auth/platform/login",null,Map.of("email",a.email,"password",PASSWORD),200).path("challengeToken").asText();}
    JsonNode request(Account a)throws Exception{return post(API+"/request",null,Map.of("challengeToken",challenge(a),"reason","BOTH_LOST"),200);}
    Map<String,Object> proof(JsonNode ticket){return new HashMap<>(Map.of("id",ticket.path("id").asText(),"recoveryToken",ticket.path("recoveryToken").asText()));}
    Map<String,Object> passwordProof(JsonNode ticket){var body=proof(ticket);body.put("password",PASSWORD);return body;}
    JsonNode vote(Account reviewer,JsonNode ticket,String decision,int expected)throws Exception{
        return post(ADMIN+"/"+ticket.path("id").asText()+"/reviews",reviewer.token,Map.of("decision",decision,
                "method","IN_PERSON","identityConfirmed",true,"password",PASSWORD),expected);
    }
    void approve(JsonNode ticket)throws Exception{vote(root(true),ticket,"APPROVE",200);vote(root(true),ticket,"APPROVE",200);}
    void access(String token,int expected)throws Exception{mvc.perform(get("/api/access/me").header("Authorization","Bearer "+token)).andExpect(status().is(expected));}

    @Test void privateTicketIsHashedAndChallengeCannotBeReusedForLoginOrAnotherRequest()throws Exception{
        var owner=root(true);String challenge=challenge(owner);
        var ticket=post(API+"/request",null,Map.of("challengeToken",challenge,"reason","DEVICE_LOST"),200);
        String hash=jdbc.queryForObject("select token_hash from mfa_account_recovery_requests where id=?",String.class,UUID.fromString(ticket.path("id").asText()));
        assertEquals(64,hash.length());assertNotEquals(ticket.path("recoveryToken").asText(),hash);
        post(API+"/request",null,Map.of("challengeToken",challenge,"reason","DEVICE_LOST"),401);
        post("/api/auth/mfa/verify",null,Map.of("challengeToken",challenge,"code",owner.codes.getFirst()),401);
        var bad=proof(ticket);bad.put("recoveryToken","A".repeat(43));
        var error=post(API+"/status",null,bad,401);assertFalse(error.has("code"));assertFalse(error.toString().contains(owner.email));
        var status=post(API+"/status",null,proof(ticket),200);assertEquals("PENDING_REVIEW",status.path("status").asText());
        assertEquals(0,status.path("approvals").asInt());assertFalse(status.has("recoveryToken"));
    }

    @Test void twoDistinctReviewersAreRequiredSelfReviewAndDuplicateVoteAreRejected()throws Exception{
        var owner=root(true);var ticket=request(owner);var first=root(true);
        vote(owner,ticket,"APPROVE",403);
        vote(root(false),ticket,"APPROVE",403);
        post(API+"/setup",null,passwordProof(ticket),401);
        var firstResult=vote(first,ticket,"APPROVE",200);assertEquals(1,firstResult.path("approvals").asInt());
        vote(first,ticket,"APPROVE",409);post(API+"/setup",null,passwordProof(ticket),401);
        assertEquals("APPROVED",vote(root(true),ticket,"APPROVE",200).path("status").asText());
        vote(root(true),ticket,"APPROVE",409);
        mvc.perform(get(ADMIN).param("size","5").header("Authorization","Bearer "+first.token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.size").value(5))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString(ticket.path("recoveryToken").asText()))));
        assertNotNull(post(API+"/setup",null,passwordProof(ticket),200).get("secret"));
    }

    @Test void reviewerMustConfirmPasswordAndIndependentIdentityCheckWithoutLosingSession()throws Exception{
        var owner=root(true);var reviewer=root(true);var ticket=request(owner);
        String path=ADMIN+"/"+ticket.path("id").asText()+"/reviews";
        var wrong=post(path,reviewer.token,Map.of("decision","APPROVE","method","IN_PERSON","identityConfirmed",true,"password","incorrect"),401);
        assertFalse(wrong.has("code"));access(reviewer.token,200);
        post(path,reviewer.token,Map.of("decision","APPROVE","identityConfirmed",false,"password",PASSWORD),400);
        assertEquals(0,post(API+"/status",null,proof(ticket),200).path("approvals").asInt());
    }

    @Test void singleRejectionClosesCaseAndNeverDisablesTheExistingAuthenticator()throws Exception{
        var owner=root(true);var ticket=request(owner);var reviewer=root(true);
        assertEquals("REJECTED",vote(reviewer,ticket,"REJECT",200).path("status").asText());
        post(API+"/setup",null,passwordProof(ticket),401);vote(root(true),ticket,"APPROVE",409);
        assertTrue(jdbc.queryForObject("select enabled from user_mfa where user_id=?",Boolean.class,owner.id));access(owner.token,200);
    }

    @Test void completionRequiresOwnerPasswordAndNewTotpRevokesOldSessionsCodesAndChallenges()throws Exception{
        var owner=root(true);var ticket=request(owner);approve(ticket);
        String oldChallenge=challenge(owner);String oldEncrypted=jdbc.queryForObject("select encrypted_secret from user_mfa where user_id=?",String.class,owner.id);
        var setup=post(API+"/setup",null,passwordProof(ticket),200);String secret=setup.path("secret").asText();
        access(owner.token,200);assertEquals(oldEncrypted,jdbc.queryForObject("select encrypted_secret from user_mfa where user_id=?",String.class,owner.id));
        // The ordinary enrollment endpoint cannot bypass the assisted case's final review checks.
        post("/api/security/mfa/confirm",owner.token,Map.of("code",otp(secret)),400);
        var body=passwordProof(ticket);body.put("code",otp(secret));body.put("password","incorrect");post(API+"/confirm",null,body,401);
        body.put("password",PASSWORD);var done=post(API+"/confirm",null,body,200);
        assertEquals(10,done.path("recoveryCodes").size());String newToken=done.path("session").path("token").asText();
        access(owner.token,401);access(newToken,200);
        post(API+"/confirm",null,body,401);
        post("/api/auth/mfa/verify",null,Map.of("challengeToken",oldChallenge,"code",owner.codes.getFirst()),401);
        post("/api/auth/mfa/verify",null,Map.of("challengeToken",challenge(owner),"code",owner.codes.getFirst()),401);
        post("/api/auth/mfa/verify",null,Map.of("challengeToken",challenge(owner),"code",done.path("recoveryCodes").get(0).asText()),200);
        assertEquals("COMPLETED",post(API+"/status",null,proof(ticket),200).path("status").asText());
        String audits=jdbc.queryForList("select action,changes from audit_events where resource_id=?",UUID.fromString(ticket.path("id").asText())).toString();
        assertTrue(audits.contains("MFA_ACCOUNT_RECOVERY_COMPLETED"));assertFalse(audits.contains(secret));assertFalse(audits.contains(ticket.path("recoveryToken").asText()));
    }

    @Test void oldFactorRemainsUsableBeforeConfirmationAndFiveFailuresCancelWithoutReplacingIt()throws Exception{
        var owner=root(true);var ticket=request(owner);approve(ticket);post(API+"/setup",null,passwordProof(ticket),200);
        post("/api/auth/mfa/verify",null,Map.of("challengeToken",challenge(owner),"code",owner.codes.getFirst()),200);
        var body=passwordProof(ticket);body.put("code","invalid");
        for(int i=0;i<4;i++)post(API+"/confirm",null,body,401);
        post(API+"/setup",null,passwordProof(ticket),200); // regeneration never resets the failure budget
        post(API+"/confirm",null,body,401);
        assertEquals("CANCELLED",post(API+"/status",null,proof(ticket),200).path("status").asText());
        assertNull(jdbc.queryForObject("select pending_secret from user_mfa where user_id=?",String.class,owner.id));
        post("/api/auth/mfa/verify",null,Map.of("challengeToken",challenge(owner),"code",owner.codes.get(1)),200);
    }

    @Test void invalidatedReviewerFactorPreventsFinalization()throws Exception{
        var owner=root(true);var ticket=request(owner);var a=root(true);var b=root(true);
        vote(a,ticket,"APPROVE",200);vote(b,ticket,"APPROVE",200);
        var setup=post(API+"/setup",null,passwordProof(ticket),200);
        jdbc.update("update user_mfa set generation=? where user_id=?",UUID.randomUUID(),b.id);
        var body=passwordProof(ticket);body.put("code",otp(setup.path("secret").asText()));post(API+"/confirm",null,body,401);
        assertEquals(1,post(API+"/status",null,proof(ticket),200).path("approvals").asInt());access(owner.token,200);
    }

    @Test void newRequestCancelsPreviousAndFourthRequestWithinADayIsBlocked()throws Exception{
        var owner=root(true);var first=request(owner);request(owner);
        assertEquals("CANCELLED",post(API+"/status",null,proof(first),200).path("status").asText());
        request(owner);post(API+"/request",null,Map.of("challengeToken",challenge(owner),"reason","BOTH_LOST"),429);
        assertEquals(3,jdbc.queryForObject("select count(*) from mfa_account_recovery_requests where user_id=?",Integer.class,owner.id));
    }

    @Test void expirationAndTargetFactorGenerationChangeInvalidateCases()throws Exception{
        var owner=root(true);var ticket=request(owner);when(clock.instant()).thenReturn(now.plus(Duration.ofHours(25)));
        assertEquals("EXPIRED",post(API+"/status",null,proof(ticket),200).path("status").asText());
        when(clock.instant()).thenReturn(now);var next=request(owner);
        jdbc.update("update user_mfa set generation=? where user_id=?",UUID.randomUUID(),owner.id);
        assertEquals("CANCELLED",post(API+"/status",null,proof(next),200).path("status").asText());
    }

    @Test void cancellingDoesNotEraseAnUnrelatedNormalMfaPreparation()throws Exception{
        var owner=root(true);var ticket=request(owner);approve(ticket);post(API+"/setup",null,passwordProof(ticket),200);
        post("/api/security/mfa/replacement",owner.token,Map.of("password",PASSWORD,"code",owner.codes.getFirst()),200);
        String other=jdbc.queryForObject("select pending_secret from user_mfa where user_id=?",String.class,owner.id);
        post(API+"/cancel",null,passwordProof(ticket),204);
        assertEquals(other,jdbc.queryForObject("select pending_secret from user_mfa where user_id=?",String.class,owner.id));
    }

    @Test void tenantsAndStudentsCannotReadOrReviewGlobalRecoveryCases()throws Exception{
        var owner=root(true);var ticket=request(owner);
        var tenant=post("/api/auth/register",null,Map.of("organizationName","Tenant aislado","organizationSlug","mfar-"+UUID.randomUUID(),"institutionType","ACADEMIA","email","owner@test.example","password",PASSWORD),201);
        var student=post("/api/auth/student/register",null,Map.of("email",UUID.randomUUID()+"@student.test","password",PASSWORD),201);
        for(var token:List.of(tenant.path("token").asText(),student.path("token").asText())){
            mvc.perform(get(ADMIN).header("Authorization","Bearer "+token)).andExpect(status().isForbidden());
            post(ADMIN+"/"+ticket.path("id").asText()+"/reviews",token,Map.of("decision","APPROVE","method","IN_PERSON","identityConfirmed",true,"password",PASSWORD),403);
        }
    }

    @Test void concurrentConfirmationsCreateExactlyOneSessionAndBackupSet()throws Exception{
        var owner=root(true);var ticket=request(owner);approve(ticket);var setup=post(API+"/setup",null,passwordProof(ticket),200);
        var body=passwordProof(ticket);body.put("code",otp(setup.path("secret").asText()));String payload=json.writeValueAsString(body);
        var pool=Executors.newFixedThreadPool(2);var start=new CountDownLatch(1);
        Callable<Integer> action=()->{assertTrue(start.await(5,TimeUnit.SECONDS));return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(API+"/confirm").contentType(MediaType.APPLICATION_JSON).content(payload)).andReturn().getResponse().getStatus();};
        try{var a=pool.submit(action);var b=pool.submit(action);start.countDown();var statuses=new ArrayList<>(List.of(a.get(20,TimeUnit.SECONDS),b.get(20,TimeUnit.SECONDS)));Collections.sort(statuses);assertEquals(List.of(200,401),statuses);}
        finally{start.countDown();pool.shutdownNow();assertTrue(pool.awaitTermination(5,TimeUnit.SECONDS));}
        assertEquals(10,jdbc.queryForObject("select count(*) from mfa_recovery_codes where user_id=? and used=false",Integer.class,owner.id));
    }

    @Test void retentionPurgesOldCasesAndTheirVotesButPreservesAudit()throws Exception{
        var owner=root(true);var ticket=request(owner);vote(root(true),ticket,"APPROVE",200);UUID id=UUID.fromString(ticket.path("id").asText());
        when(clock.instant()).thenReturn(now.plus(Duration.ofDays(33)));assertTrue(service.cleanup()>0);
        assertEquals(0,jdbc.queryForObject("select count(*) from mfa_account_recovery_requests where id=?",Integer.class,id));
        assertEquals(0,jdbc.queryForObject("select count(*) from mfa_account_recovery_reviews where request_id=?",Integer.class,id));
        assertTrue(jdbc.queryForObject("select count(*) from audit_events where resource_id=?",Integer.class,id)>0);
    }

    @Test void concurrentDistinctReviewersProduceExactlyTwoApprovals()throws Exception{
        var owner=root(true);var ticket=request(owner);var a=root(true);var b=root(true);
        var pool=Executors.newFixedThreadPool(2);var start=new CountDownLatch(1);
        Callable<Integer> first=()->{assertTrue(start.await(5,TimeUnit.SECONDS));return vote(a,ticket,"APPROVE",200).path("approvals").asInt();};
        Callable<Integer> second=()->{assertTrue(start.await(5,TimeUnit.SECONDS));return vote(b,ticket,"APPROVE",200).path("approvals").asInt();};
        try{var x=pool.submit(first);var y=pool.submit(second);start.countDown();var counts=new ArrayList<>(List.of(x.get(20,TimeUnit.SECONDS),y.get(20,TimeUnit.SECONDS)));Collections.sort(counts);assertEquals(List.of(1,2),counts);}
        finally{start.countDown();pool.shutdownNow();assertTrue(pool.awaitTermination(5,TimeUnit.SECONDS));}
        assertEquals("APPROVED",post(API+"/status",null,proof(ticket),200).path("status").asText());
    }

    @Test void disabledTargetAndDisabledReviewerCannotCompleteRecovery()throws Exception{
        var owner=root(true);var ticket=request(owner);var reviewer=root(true);vote(reviewer,ticket,"APPROVE",200);vote(root(true),ticket,"APPROVE",200);
        jdbc.update("update app_users set active=false where id=?",reviewer.id);post(API+"/setup",null,passwordProof(ticket),401);
        jdbc.update("update app_users set active=false where id=?",owner.id);
        assertEquals("CANCELLED",post(API+"/status",null,proof(ticket),200).path("status").asText());
    }

    @Test void databaseRejectsSelfReviewAndMismatchedTargetEvenOutsideTheService()throws Exception{
        try(var connection=Objects.requireNonNull(jdbc.getDataSource()).getConnection()){
            Assumptions.assumeTrue("PostgreSQL".equals(connection.getMetaData().getDatabaseProductName()),"Flyway constraints are tested on PostgreSQL in CI.");
        }
        var owner=root(true);var ticket=request(owner);var reviewer=root(true);UUID id=UUID.fromString(ticket.path("id").asText());
        UUID generation=jdbc.queryForObject("select generation from user_mfa where user_id=?",UUID.class,reviewer.id);
        String sql="insert into mfa_account_recovery_reviews(id,request_id,target_user_id,reviewer_id,reviewer_generation,decision,method,identity_confirmed,created_at) values(?,?,?,?,?,'APPROVE','IN_PERSON',true,?)";
        assertThrows(org.springframework.dao.DataIntegrityViolationException.class,()->jdbc.update(sql,UUID.randomUUID(),id,owner.id,owner.id,generation,java.sql.Timestamp.from(now)));
        assertThrows(org.springframework.dao.DataIntegrityViolationException.class,()->jdbc.update(sql,UUID.randomUUID(),id,reviewer.id,owner.id,generation,java.sql.Timestamp.from(now)));
        assertEquals(0,jdbc.queryForObject("select count(*) from mfa_account_recovery_reviews where request_id=?",Integer.class,id));
    }

    @Test void passwordFailuresAcrossOwnerEndpointsShareThePersistentCaseBudget()throws Exception{
        var owner=root(true);var ticket=request(owner);approve(ticket);
        var wrong=passwordProof(ticket);wrong.put("password","incorrect");
        for(int i=0;i<3;i++)post(API+"/setup",null,wrong,401);
        post(API+"/cancel",null,wrong,401);
        var setup=post(API+"/setup",null,passwordProof(ticket),200); // a new QR never resets failures
        wrong.put("code",otp(setup.path("secret").asText()));post(API+"/confirm",null,wrong,401);
        assertEquals("CANCELLED",post(API+"/status",null,proof(ticket),200).path("status").asText());
        assertEquals(5,jdbc.queryForObject("select attempts from mfa_account_recovery_requests where id=?",Integer.class,UUID.fromString(ticket.path("id").asText())));
        post(API+"/setup",null,passwordProof(ticket),401);access(owner.token,200);
    }
}
