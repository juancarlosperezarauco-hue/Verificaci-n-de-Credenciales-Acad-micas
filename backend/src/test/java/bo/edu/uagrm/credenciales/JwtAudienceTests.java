package bo.edu.uagrm.credenciales;

import static org.junit.jupiter.api.Assertions.*;
import bo.edu.uagrm.credenciales.security.JwtService;
import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.exceptions.JWTVerificationException;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class JwtAudienceTests {
    private final String key="private-test-signing-key-for-audience-validation";
    private final JwtService service=new JwtService(key,60);
    private String token(String issuer,String audience,Instant expires){
        return JWT.create().withIssuer(issuer).withAudience(audience).withSubject(UUID.randomUUID().toString())
                .withJWTId(UUID.randomUUID().toString()).withExpiresAt(expires).sign(Algorithm.HMAC256(key));
    }
    @Test void rejectsWrongOrMissingAudienceEvenWithCorrectSignature(){
        for(String audience:new String[]{null,"another-api"})
            assertThrows(JWTVerificationException.class,()->service.verify(token("uagrm-credentials",audience,Instant.now().plusSeconds(60))));
    }
    @Test void rejectsWrongIssuerAndExpiredTokens(){
        assertThrows(JWTVerificationException.class,()->service.verify(token("another-issuer",JwtService.AUDIENCE,Instant.now().plusSeconds(60))));
        assertThrows(JWTVerificationException.class,()->service.verify(token("uagrm-credentials",JwtService.AUDIENCE,Instant.now().minusSeconds(60))));
    }
    @Test void acceptsOwnedAudienceAndBoundsLifetimeConfiguration(){
        assertNotNull(service.verify(token("uagrm-credentials",JwtService.AUDIENCE,Instant.now().plusSeconds(60))));
        assertThrows(IllegalArgumentException.class,()->new JwtService(key,0));
        assertThrows(IllegalArgumentException.class,()->new JwtService(key,1441));
    }
}
