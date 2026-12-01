package bo.edu.uagrm.credenciales.security;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import bo.edu.uagrm.credenciales.audit.AuditTrail;
import bo.edu.uagrm.credenciales.user.UserRole;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class SessionIdleTests {
    private final Instant now=Instant.parse("2026-12-01T04:00:00Z");
    private final Clock clock=Clock.fixed(now,ZoneOffset.UTC);
    private final LoginSessionRepository repository=mock(LoginSessionRepository.class);
    private final SessionRegistry registry=new SessionRegistry(repository,mock(AuditTrail.class),clock,30);
    private final UserPrincipal principal=new UserPrincipal(UUID.randomUUID(),UUID.randomUUID(),"test@example.test","",UserRole.CUSTOM,true);

    private LoginSession session(){
        var row=new LoginSession();row.id=UUID.randomUUID();row.userId=principal.userId();row.tenantId=principal.tenantId();
        row.lastSeenAt=now.minusSeconds(60);row.expiresAt=now.plusSeconds(3600);row.mfaVerified=true;
        when(repository.findById(row.id)).thenReturn(Optional.of(row));return row;
    }
    @Test void loadsValidSessionAndMfaWithOneDatabaseRead(){
        var row=session();var result=registry.authenticate(row.id,principal).orElseThrow();
        assertEquals(row.id,result.sessionId());assertTrue(result.mfaVerified());verify(repository,times(1)).findById(row.id);
    }
    @Test void idleBoundaryExpiresEvenWhenJwtHasNotExpired(){
        var row=session();row.lastSeenAt=now.minusSeconds(1800);assertFalse(registry.valid(row.id,principal));
        row.lastSeenAt=now.minusSeconds(1799);assertTrue(registry.valid(row.id,principal));
    }
    @Test void activityCannotReviveRevokedExpiredForeignOrStaleSessions(){
        var row=session();row.revokedAt=now;assertFalse(registry.valid(row.id,principal));row.revokedAt=null;
        row.expiresAt=now;assertFalse(registry.valid(row.id,principal));row.expiresAt=now.plusSeconds(100);
        row.tenantId=UUID.randomUUID();assertFalse(registry.valid(row.id,principal));row.tenantId=principal.tenantId();
        row.securityVersion=1;assertFalse(registry.valid(row.id,principal));
    }
    @Test void validatesIdleConfigurationAndUsesClockForTouch(){
        assertThrows(IllegalArgumentException.class,()->new SessionRegistry(repository,mock(AuditTrail.class),clock,0));
        var id=UUID.randomUUID();registry.touch(id);verify(repository).touch(id,now,now.minusSeconds(60));
    }
}
