package bo.edu.uagrm.credenciales.security;

import bo.edu.uagrm.credenciales.audit.*;
import bo.edu.uagrm.credenciales.rbac.AccessService;
import bo.edu.uagrm.credenciales.user.*;
import jakarta.persistence.EntityManager;
import java.time.*;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static bo.edu.uagrm.credenciales.security.MfaAccountRecovery.Status.*;
import static bo.edu.uagrm.credenciales.security.MfaAccountRecoveryReview.Decision.*;
import static bo.edu.uagrm.credenciales.audit.AuditAction.*;

/** Recovery never grants a session until the owner proves possession of the new TOTP. */
@Service
@Transactional
public class MfaAccountRecoveryService {
    private final MfaAccountRecoveryRepository requests;
    private final MfaAccountRecoveryReviewRepository reviews;
    private final UserMfaRepository configs;
    private final MfaChallengeRepository challenges;
    private final AppUserRepository users;
    private final AccessService access;
    private final PasswordEncoder passwords;
    private final MfaService mfa;
    private final MfaCrypto crypto;
    private final MfaTotp totp;
    private final AuditTrail audit;
    private final Clock clock;
    private final EntityManager em;
    private final int retentionDays;

    public MfaAccountRecoveryService(MfaAccountRecoveryRepository requests,MfaAccountRecoveryReviewRepository reviews,
            UserMfaRepository configs,MfaChallengeRepository challenges,AppUserRepository users,AccessService access,
            PasswordEncoder passwords,MfaService mfa,MfaCrypto crypto,MfaTotp totp,AuditTrail audit,Clock clock,
            EntityManager em,@Value("${app.security.retention-days:30}") int retentionDays){
        this.requests=requests;this.reviews=reviews;this.configs=configs;this.challenges=challenges;this.users=users;
        this.access=access;this.passwords=passwords;this.mfa=mfa;this.crypto=crypto;this.totp=totp;this.audit=audit;
        this.clock=clock;this.em=em;this.retentionDays=retentionDays;
        if(retentionDays<7||retentionDays>365)throw new IllegalArgumentException("Retención de seguridad inválida.");
    }

    public record Ticket(UUID id,String recoveryToken,Instant expiresAt){
        @Override public String toString(){return "MfaRecoveryTicket[redacted]";}
    }
    public record Progress(UUID id,String status,int approvals,Instant expiresAt){}
    public record CaseView(UUID id,UUID userId,String name,String email,String organization,String role,
            String reason,String status,int approvals,String myDecision,boolean canReview,Instant createdAt,Instant expiresAt){}
    public record Cases(List<CaseView> content,int number,int size,long totalElements,int totalPages){}

    public Optional<Ticket> request(String rawChallenge,MfaAccountRecovery.Reason reason){
        var challenge=challenges.findByTokenHash(MfaCrypto.hash(rawChallenge.strip())).orElse(null);
        if(challenge==null||challenge.consumed||challenge.attempts>=5||!challenge.expiresAt.isAfter(Instant.now()))return Optional.empty();
        var config=configs.locked(challenge.userId).orElse(null);
        var user=users.findById(challenge.userId).orElse(null);
        if(config==null||!config.enabled||!config.generation.equals(challenge.generation)||!eligibleOwner(user))return Optional.empty();
        if(requests.countByUserIdAndCreatedAtAfter(user.getId(),clock.instant().minus(Duration.ofDays(1)))>=3)
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"Solo puedes abrir tres solicitudes en 24 horas.");
        // Serialize per MFA configuration before touching any case (same order in every operation).
        for(var previous:requests.findByUserIdAndStatusIn(user.getId(),List.of(PENDING_REVIEW,APPROVED)))
            close(previous,config,CANCELLED);
        requests.flush(); // release the partial unique index before inserting a replacement
        var row=new MfaAccountRecovery();row.id=UUID.randomUUID();row.userId=user.getId();
        row.tenantId=user.getTenant()==null?null:user.getTenant().getId();row.generation=config.generation;
        String token=MfaCrypto.randomToken();row.tokenHash=ticketHash(row.id,token);row.reason=reason;row.status=PENDING_REVIEW;
        row.createdAt=clock.instant();row.expiresAt=row.createdAt.plus(Duration.ofHours(24));requests.saveAndFlush(row);
        challenge.consumed=true;event(MFA_ACCOUNT_RECOVERY_REQUESTED,row);
        return Optional.of(new Ticket(row.id,token,row.expiresAt));
    }

    public Optional<Progress> status(UUID id,String token){
        var locked=ownerCase(id,token);if(locked==null)return Optional.empty();
        refresh(locked.row,locked.config);
        return Optional.of(progress(locked.row));
    }

    public Optional<MfaService.Setup> setup(UUID id,String token,String password){
        var locked=ownerCase(id,token);if(locked==null)return Optional.empty();
        var row=locked.row;var config=locked.config;
        if(!refresh(row,config)||row.status!=APPROVED||validApprovals(row.id)!=2||!passwordProof(row,config,password))return Optional.empty();
        var prepared=mfa.prepare(access.principal(users.findById(row.userId).orElseThrow()),config);
        config.pendingUntil=prepared.expiresAt().isBefore(row.expiresAt)?prepared.expiresAt():row.expiresAt;
        config.pendingRecoveryId=row.id;row.pendingSecretHash=secretHash(row.id,prepared.secret());
        return Optional.of(new MfaService.Setup(prepared.secret(),prepared.otpauthUri(),config.pendingUntil));
    }

    /** Failure is returned, not thrown, so expiry and attempt counters commit. */
    public Optional<MfaService.Enabled> confirm(UUID id,String token,String password,String code){
        var locked=ownerCase(id,token);if(locked==null)return Optional.empty();
        var row=locked.row;var config=locked.config;
        if(!refresh(row,config)||row.status!=APPROVED||validApprovals(row.id)!=2)return Optional.empty();
        row.attempts++;
        String secret=ownedPreparation(row,config)?crypto.decrypt(row.userId,config.pendingSecret):null;
        long counter=secret==null||config.pendingUntil==null||!config.pendingUntil.isAfter(clock.instant())
                ?-1:totp.match(secret,code,-1);
        if(!ownerPassword(row,password)||counter<0){
            if(row.attempts>=5)close(row,config,CANCELLED);
            return Optional.empty();
        }
        config.encryptedSecret=crypto.encrypt(row.userId,secret);config.lastCounter=counter;
        config.pendingSecret=null;config.pendingUntil=null;config.pendingRecoveryId=null;
        row.status=COMPLETED;row.completedAt=clock.instant();row.pendingSecretHash=null;
        event(MFA_ACCOUNT_RECOVERY_COMPLETED,row);
        return Optional.of(mfa.renewed(access.principal(users.findById(row.userId).orElseThrow()),config,MFA_REPLACED));
    }

    public boolean cancel(UUID id,String token,String password){
        var locked=ownerCase(id,token);if(locked==null)return false;
        if(!refresh(locked.row,locked.config)||!passwordProof(locked.row,locked.config,password))return false;
        close(locked.row,locked.config,CANCELLED);return true;
    }

    public Progress review(UserPrincipal reviewer,UUID id,MfaAccountRecoveryReview.Decision decision,
            MfaAccountRecoveryReview.Method method,boolean identityConfirmed,String password){
        requireRoot(reviewer);
        if(!eligibleReviewer(reviewer.userId())||!reviewer.mfaVerified())
            throw new AccessDeniedException("Habilita MFA e ingresa con el segundo factor antes de revisar.");
        var actor=users.findById(reviewer.userId()).orElseThrow();
        if(!passwords.matches(password,actor.getPasswordHash()))
            throw new org.springframework.security.authentication.BadCredentialsException("Contraseña actual incorrecta.");
        if(decision==APPROVE&&(method==null||!identityConfirmed))
            throw new IllegalArgumentException("Confirma la identidad por un canal independiente y selecciona el método.");
        UUID owner=requests.owner(id).orElseThrow(()->new IllegalArgumentException("Solicitud no disponible."));
        if(owner.equals(reviewer.userId()))throw new AccessDeniedException("No puedes revisar tu propia recuperación.");
        var config=configs.locked(owner).orElseThrow(()->new IllegalArgumentException("Solicitud no disponible."));
        var row=requests.locked(id).orElseThrow();
        if(!row.open()||!row.expiresAt.isAfter(clock.instant())||!targetCurrent(row,config))
            throw new ResponseStatusException(HttpStatus.CONFLICT,"La solicitud ya no admite revisiones.");
        if(validApprovals(id)>=2)
            throw new ResponseStatusException(HttpStatus.CONFLICT,"La solicitud ya tiene dos aprobaciones válidas.");
        if(reviews.existsByRequestIdAndReviewerId(id,reviewer.userId()))
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Ya registraste una decisión para esta solicitud.");
        var vote=new MfaAccountRecoveryReview();vote.id=UUID.randomUUID();vote.requestId=id;vote.targetUserId=owner;
        vote.reviewerId=reviewer.userId();vote.reviewerGeneration=configs.findById(reviewer.userId()).orElseThrow().generation;
        vote.decision=decision;vote.method=method;vote.identityConfirmed=identityConfirmed;vote.createdAt=clock.instant();
        reviews.saveAndFlush(vote);event(MFA_ACCOUNT_RECOVERY_REVIEWED,row);
        if(decision==REJECT)close(row,config,REJECTED);
        else if(validApprovals(id)==2){row.status=APPROVED;event(MFA_ACCOUNT_RECOVERY_APPROVED,row);}
        return progress(row);
    }

    @Transactional(readOnly=true)
    public Cases list(UserPrincipal viewer,int page,int size){
        requireRoot(viewer);
        if(page<0||page>10000||size<1||size>50)throw new IllegalArgumentException("Paginación inválida.");
        var result=requests.findAll(PageRequest.of(page,size,Sort.by(Sort.Order.desc("createdAt"),Sort.Order.asc("id"))));
        var ids=result.getContent().stream().map(r->r.id).toList();
        var votes=ids.isEmpty()?List.<MfaAccountRecoveryReview>of():reviews.findByRequestIdIn(ids);
        Set<UUID> userIds=new HashSet<>();result.forEach(r->userIds.add(r.userId));votes.forEach(v->userIds.add(v.reviewerId));
        var accounts=userIds.isEmpty()?Map.<UUID,AppUser>of():users.findByIdIn(userIds).stream().collect(Collectors.toMap(AppUser::getId,Function.identity()));
        var factors=userIds.isEmpty()?Map.<UUID,UserMfa>of():configs.findAllById(userIds).stream().collect(Collectors.toMap(m->m.userId,Function.identity()));
        boolean reviewerReady=viewer.mfaVerified()&&eligibleReviewer(viewer.userId());
        var rows=result.getContent().stream().map(r->{
            var ownVotes=votes.stream().filter(v->v.requestId.equals(r.id)).toList();
            int count=(int)ownVotes.stream().filter(v->validVote(v,accounts.get(v.reviewerId),factors.get(v.reviewerId))).count();
            String mine=ownVotes.stream().filter(v->v.reviewerId.equals(viewer.userId())).map(v->v.decision.name()).findFirst().orElse(null);
            var account=accounts.get(r.userId);var factor=factors.get(r.userId);
            String state=r.open()&&!r.expiresAt.isAfter(clock.instant())?EXPIRED.name():r.status.name();
            boolean current=factor!=null&&factor.enabled&&factor.generation.equals(r.generation)&&eligibleOwner(account);
            if(r.open()&&!current)state=CANCELLED.name();
            boolean can=reviewerReady&&r.open()&&current&&r.expiresAt.isAfter(clock.instant())&&!r.userId.equals(viewer.userId())&&mine==null&&count<2;
            return new CaseView(r.id,r.userId,account==null?null:account.getFullName(),account==null?null:account.getEmail(),
                    account==null||account.getTenant()==null?null:account.getTenant().getName(),account==null?null:account.getRole().name(),
                    r.reason.name(),state,count,mine,can,r.createdAt,r.expiresAt);
        }).toList();
        return new Cases(rows,page,size,result.getTotalElements(),result.getTotalPages());
    }

    private record Locked(MfaAccountRecovery row,UserMfa config){}
    private Locked ownerCase(UUID id,String token){
        String hash=ticketHash(id,token);
        var owner=requests.owner(id,hash).orElse(null);if(owner==null)return null;
        var config=configs.locked(owner).orElse(null);if(config==null)return null;
        var row=requests.locked(id).orElse(null);
        return row!=null&&row.tokenHash.equals(hash)?new Locked(row,config):null;
    }
    private boolean refresh(MfaAccountRecovery row,UserMfa config){
        if(!row.open())return false;
        if(!row.expiresAt.isAfter(clock.instant())){close(row,config,EXPIRED);return false;}
        if(!targetCurrent(row,config)){close(row,config,CANCELLED);return false;}
        return true;
    }
    private boolean targetCurrent(MfaAccountRecovery row,UserMfa config){
        var user=users.findById(row.userId).orElse(null);
        return config.enabled&&row.generation.equals(config.generation)&&eligibleOwner(user)
                &&Objects.equals(row.tenantId,user.getTenant()==null?null:user.getTenant().getId());
    }
    private boolean eligibleOwner(AppUser user){
        return user!=null&&Set.of(UserRole.SUPER_ADMIN,UserRole.TENANT_ADMIN,UserRole.ADMIN).contains(user.getRole())&&access.principal(user).enabled();
    }
    private boolean ownerPassword(MfaAccountRecovery row,String password){
        return users.findById(row.userId).filter(u->passwords.matches(password,u.getPasswordHash())).isPresent();
    }
    private boolean passwordProof(MfaAccountRecovery row,UserMfa config,String password){
        if(ownerPassword(row,password))return true;
        row.attempts++;
        if(row.attempts>=5)close(row,config,CANCELLED);
        return false;
    }
    private boolean eligibleReviewer(UUID id){
        var user=users.findById(id).orElse(null);
        return rootAccount(user)&&configs.findById(id).map(c->c.enabled).orElse(false);
    }
    private static boolean rootAccount(AppUser u){return u!=null&&u.isActive()&&u.getTenant()==null&&u.getRole()==UserRole.SUPER_ADMIN;}
    private static void requireRoot(UserPrincipal principal){
        if(principal==null||!principal.enabled()||principal.role()!=UserRole.SUPER_ADMIN||principal.tenantId()!=null)
            throw new AccessDeniedException("Solo superadministración global.");
    }
    private boolean validVote(MfaAccountRecoveryReview v,AppUser user,UserMfa config){
        return v.decision==APPROVE&&v.identityConfirmed&&v.method!=null&&rootAccount(user)&&config!=null&&config.enabled
                &&config.generation.equals(v.reviewerGeneration);
    }
    private int validApprovals(UUID id){
        return (int)reviews.findByRequestId(id).stream().filter(v->validVote(v,users.findById(v.reviewerId).orElse(null),configs.findById(v.reviewerId).orElse(null))).count();
    }
    private Progress progress(MfaAccountRecovery row){return new Progress(row.id,row.status.name(),validApprovals(row.id),row.expiresAt);}
    private boolean ownedPreparation(MfaAccountRecovery row,UserMfa config){
        return row.id.equals(config.pendingRecoveryId)&&row.generation.equals(config.generation)&&config.pendingSecret!=null
                &&row.pendingSecretHash!=null&&row.pendingSecretHash.equals(secretHash(row.id,crypto.decrypt(row.userId,config.pendingSecret)));
    }
    private void close(MfaAccountRecovery row,UserMfa config,MfaAccountRecovery.Status state){
        if(ownedPreparation(row,config)){config.pendingSecret=null;config.pendingUntil=null;config.pendingRecoveryId=null;}
        row.pendingSecretHash=null;row.status=state;
        event(state==REJECTED?MFA_ACCOUNT_RECOVERY_REJECTED:MFA_ACCOUNT_RECOVERY_CANCELLED,row);
    }
    private void event(AuditAction action,MfaAccountRecovery row){audit.record(action,row.tenantId,AuditTrail.Resource.MFA_RECOVERY,row.id);}
    private static String ticketHash(UUID id,String token){return MfaCrypto.hash("mfa-account-recovery:"+id+":"+token.strip());}
    private static String secretHash(UUID id,String secret){return MfaCrypto.hash("mfa-recovery-preparation:"+id+":"+secret);}

    public int cleanup(){
        Instant cutoff=clock.instant().minus(Duration.ofDays(retentionDays));
        var ids=em.createQuery("select r.id from MfaAccountRecovery r where r.expiresAt<:cutoff order by r.expiresAt",UUID.class)
                .setParameter("cutoff",cutoff).setMaxResults(100).getResultList();
        if(ids.isEmpty())return 0;
        reviews.deleteForRequests(ids);
        int count=em.createQuery("delete from MfaAccountRecovery r where r.id in :ids and r.expiresAt<:cutoff")
                .setParameter("ids",ids).setParameter("cutoff",cutoff).executeUpdate();
        audit.record(SECURITY_RECORDS_PURGED,null,AuditTrail.Resource.MFA_RECOVERY,
                UUID.fromString("00000000-0000-0000-0000-000000000024"),AuditTrail.Change.purged(count));
        return count;
    }
}
