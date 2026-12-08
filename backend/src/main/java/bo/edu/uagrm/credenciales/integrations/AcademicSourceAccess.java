package bo.edu.uagrm.credenciales.integrations;

import bo.edu.uagrm.credenciales.identity.StudentAccount;
import bo.edu.uagrm.credenciales.identityreview.IdentityReviewService;
import bo.edu.uagrm.credenciales.shared.TenantAccess;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

/** A self-declared CI must not become an oracle into another person's institutional record. */
@Service
public class AcademicSourceAccess {
    private final TenantAccess access;
    private final IdentityReviewService identities;

    public AcademicSourceAccess(TenantAccess access, IdentityReviewService identities) {
        this.access = access;
        this.identities = identities;
    }

    public StudentAccount authorize(UUID tenant, UUID student) {
        var account = access.linked(student, tenant, true);
        if (!account.isEmailVerified() || !account.isProfileComplete())
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Completa y verifica la identidad del estudiante antes de consultar la fuente"
                        + " institucional.");
        boolean verified =
                identities.own(student).submissions().stream()
                        .anyMatch(review ->
                                tenant.equals(review.tenantId())
                                        && review.sharingActive()
                                        && !review.profileChanged()
                                        && "VERIFIED".equals(review.effectiveStatus()));
        if (!verified)
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "La institución debe verificar la identidad actual antes de consultar su fuente"
                        + " académica.");
        return account;
    }
}
