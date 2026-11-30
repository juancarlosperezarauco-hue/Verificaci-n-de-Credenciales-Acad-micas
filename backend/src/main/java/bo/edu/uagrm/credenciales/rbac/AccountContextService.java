package bo.edu.uagrm.credenciales.rbac;

import bo.edu.uagrm.credenciales.platform.GovernanceRepository;
import bo.edu.uagrm.credenciales.platform.OrganizationGovernance;
import bo.edu.uagrm.credenciales.platform.OrganizationStatus;
import bo.edu.uagrm.credenciales.security.UserPrincipal;
import bo.edu.uagrm.credenciales.tenant.InstitutionType;
import bo.edu.uagrm.credenciales.tenant.TenantRepository;
import bo.edu.uagrm.credenciales.user.UserRole;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Read-only account context. Tenant identity is always resolved from authentication. */
@Service
@Transactional(readOnly = true)
public class AccountContextService {
    public enum Scope { PLATFORM, TENANT, STUDENT }
    public record TenantContext(UUID id, String name, String slug, InstitutionType institutionType,
                                OrganizationStatus status) {}
    public record Context(UUID userId, UUID tenantId, UserRole role, Set<String> permissions,
                          boolean onboarding, Scope scope, TenantContext tenant) {}

    private final TenantRepository tenants;
    private final GovernanceRepository governance;

    public AccountContextService(TenantRepository tenants, GovernanceRepository governance) {
        this.tenants = tenants;
        this.governance = governance;
    }

    public Context current(UserPrincipal principal) {
        Scope scope = switch (principal.role()) {
            case SUPER_ADMIN -> Scope.PLATFORM;
            case STUDENT -> Scope.STUDENT;
            default -> Scope.TENANT;
        };
        TenantContext tenant = null;
        if (scope == Scope.TENANT) {
            if (principal.tenantId() == null) throw invalidContext();
            var institution = tenants.findById(principal.tenantId()).orElseThrow(this::invalidContext);
            var status = governance.findById(institution.getId()).map(OrganizationGovernance::getStatus)
                    .orElse(institution.isActive() ? OrganizationStatus.ACTIVE : OrganizationStatus.INACTIVE);
            tenant = new TenantContext(institution.getId(), institution.getName(), institution.getSlug(),
                    institution.getInstitutionType(), status);
        } else if (principal.tenantId() != null) {
            throw invalidContext();
        }
        return new Context(principal.userId(), principal.tenantId(), principal.role(), principal.permissions(),
                principal.onboarding(), scope, tenant);
    }

    private ResponseStatusException invalidContext() {
        return new ResponseStatusException(HttpStatus.FORBIDDEN, "Contexto de cuenta no válido.");
    }
}
