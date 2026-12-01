package bo.edu.uagrm.credenciales.platform;
import bo.edu.uagrm.credenciales.audit.*;
import static bo.edu.uagrm.credenciales.audit.AuditAction.*;
import static bo.edu.uagrm.credenciales.audit.AuditTrail.Resource.*;


import bo.edu.uagrm.credenciales.tenant.*;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional
public class PlatformService {
    private final AuditTrail audit;
    private final TenantRepository tenants;
    private final GovernanceRepository governance;
    private final StatusEventRepository events;
    private final OrganizationProfileRepository profiles;

    public PlatformService(TenantRepository tenants, GovernanceRepository governance,
                           StatusEventRepository events, OrganizationProfileRepository profiles,AuditTrail audit) {
        this.audit=audit;this.tenants = tenants;
        this.governance = governance;
        this.events = events;
        this.profiles = profiles;
    }

    public record Organization(UUID id, String name, String slug, InstitutionType institutionType,
                               boolean active, OrganizationStatus status, String reviewNote,
                               List<OrganizationStatus> allowedTransitions) {}

    private Tenant tenant(UUID id) {
        return tenants.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private OrganizationStatus status(Tenant tenant) {
        return governance.findById(tenant.getId()).map(OrganizationGovernance::getStatus)
                .orElse(tenant.isActive() ? OrganizationStatus.ACTIVE : OrganizationStatus.INACTIVE);
    }

    private Organization response(Tenant tenant) {
        OrganizationStatus state = status(tenant);
        String note = events.findFirstByTenantIdOrderByCreatedAtDesc(tenant.getId())
                .map(OrganizationStatusEvent::getReason).orElse(null);
        return new Organization(tenant.getId(), tenant.getName(), tenant.getSlug(), tenant.getInstitutionType(),
                tenant.isActive(), state, note, transitions(state));
    }

    public static List<OrganizationStatus> transitions(OrganizationStatus state) {
        return switch (state) {
            case PENDING_REVIEW -> List.of(OrganizationStatus.ACTIVE, OrganizationStatus.OBSERVED,
                    OrganizationStatus.REJECTED, OrganizationStatus.INACTIVE);
            case OBSERVED -> List.of(OrganizationStatus.PENDING_REVIEW, OrganizationStatus.ACTIVE,
                    OrganizationStatus.REJECTED, OrganizationStatus.INACTIVE);
            case ACTIVE -> List.of(OrganizationStatus.OBSERVED, OrganizationStatus.SUSPENDED, OrganizationStatus.INACTIVE);
            case SUSPENDED -> List.of(OrganizationStatus.ACTIVE, OrganizationStatus.OBSERVED, OrganizationStatus.INACTIVE);
            case REJECTED -> List.of(OrganizationStatus.PENDING_REVIEW, OrganizationStatus.OBSERVED, OrganizationStatus.INACTIVE);
            case INACTIVE -> List.of(OrganizationStatus.PENDING_REVIEW, OrganizationStatus.OBSERVED);
        };
    }

    @Transactional(readOnly = true)
    public List<Organization> list() { return responses(tenants.findAll()); }

    public record Counts(long total,long active,long pendingReview) {}
    public record OrganizationPage(List<Organization> items,long total,int page,int size,Counts counts) {}

    @Transactional(readOnly=true)
    public OrganizationPage page(int page,int size,String query,OrganizationStatus status) {
        bo.edu.uagrm.credenciales.shared.ResultPage.validate(page,size);
        String term=query==null?"":query.strip().toLowerCase(java.util.Locale.ROOT);
        if(term.length()>100)throw new IllegalArgumentException("La búsqueda admite hasta 100 caracteres.");
        String needle="%"+term.replace("\\","\\\\").replace("%","\\%").replace("_","\\_")+"%";
        org.springframework.data.jpa.domain.Specification<Tenant> filter=(root,criteria,builder)->{
            var predicates=new java.util.ArrayList<jakarta.persistence.criteria.Predicate>();
            if(!term.isEmpty())predicates.add(builder.or(
                    builder.like(builder.lower(root.get("name")),needle,'\\'),
                    builder.like(builder.lower(root.get("slug")),needle,'\\'),
                    builder.like(builder.lower(root.get("institutionType").as(String.class)),needle,'\\')));
            if(status!=null) {
                var any=criteria.subquery(UUID.class);var known=any.from(OrganizationGovernance.class);
                any.select(known.get("tenantId")).where(builder.equal(known.get("tenantId"),root.get("id")));
                var matching=criteria.subquery(UUID.class);var state=matching.from(OrganizationGovernance.class);
                matching.select(state.get("tenantId")).where(builder.equal(state.get("tenantId"),root.get("id")),builder.equal(state.get("status"),status));
                var fallback=status==OrganizationStatus.ACTIVE?builder.isTrue(root.get("active")):
                        status==OrganizationStatus.INACTIVE?builder.isFalse(root.get("active")):builder.disjunction();
                predicates.add(builder.or(builder.exists(matching),builder.and(builder.not(builder.exists(any)),fallback)));
            }
            return builder.and(predicates.toArray(jakarta.persistence.criteria.Predicate[]::new));
        };
        var result=tenants.findAll(filter,org.springframework.data.domain.PageRequest.of(page,size,
                org.springframework.data.domain.Sort.by(org.springframework.data.domain.Sort.Direction.DESC,"createdAt","id")));
        var counts=tenants.platformCounts();
        return new OrganizationPage(responses(result.getContent()),result.getTotalElements(),page,size,
                new Counts(counts.getTotal(),counts.getActive(),counts.getPendingReview()));
    }

    private List<Organization> responses(List<Tenant> rows) {
        if(rows.isEmpty())return List.of();
        var ids=rows.stream().map(Tenant::getId).toList();
        java.util.Map<UUID,OrganizationStatus> states=new java.util.HashMap<>();
        governance.findAllById(ids).forEach(g->states.put(g.getTenantId(),g.getStatus()));
        java.util.Map<UUID,String> notes=new java.util.HashMap<>();
        events.latestForTenants(ids).forEach(e->notes.putIfAbsent(e.getTenantId(),e.getReason()));
        return rows.stream().map(t->{
            var state=states.getOrDefault(t.getId(),t.isActive()?OrganizationStatus.ACTIVE:OrganizationStatus.INACTIVE);
            return new Organization(t.getId(),t.getName(),t.getSlug(),t.getInstitutionType(),t.isActive(),state,
                    notes.get(t.getId()),transitions(state));
        }).toList();
    }

    @Transactional(readOnly = true)
    public Organization get(UUID id) { return response(tenant(id)); }

    public Organization change(UUID id, UUID actor, OrganizationStatus next, String reason) {
        Tenant tenant = tenants.findLockedById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        OrganizationStatus previous = status(tenant);
        if (!transitions(previous).contains(next)) throw new IllegalArgumentException("El cambio de estado no está permitido.");
        if (next == OrganizationStatus.ACTIVE && !profiles.existsById(id)) {
            throw new IllegalArgumentException("La organización debe completar sus datos institucionales antes de ser aprobada.");
        }
        return recordChange(tenant, actor, previous, next, reason);
    }

    public Organization submitReview(UUID id, UUID actor) {
        Tenant tenant = tenants.findLockedById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        OrganizationStatus previous = status(tenant);
        if (!profiles.existsById(id)) throw new IllegalArgumentException("Completa y guarda los datos institucionales antes de enviar a revisión.");
        if (previous == OrganizationStatus.PENDING_REVIEW) return response(tenant);
        if (previous != OrganizationStatus.OBSERVED) throw new IllegalArgumentException("La organización no admite un reenvío a revisión en su estado actual.");
        return recordChange(tenant, actor, previous, OrganizationStatus.PENDING_REVIEW, "Correcciones enviadas a revisión por el administrador institucional.");
    }

    private Organization recordChange(Tenant tenant, UUID actor, OrganizationStatus previous,
                                      OrganizationStatus next, String reason) {
        var state = governance.findById(tenant.getId())
                .orElseGet(() -> new OrganizationGovernance(tenant.getId(), previous));
        state.change(next);
        governance.save(state);
        tenant.setActive(next == OrganizationStatus.ACTIVE);
        events.saveAndFlush(new OrganizationStatusEvent(tenant.getId(), actor, previous, next, reason.trim()));
        audit.record(ORGANIZATION_STATUS_CHANGED,tenant.getId(),ORGANIZATION,tenant.getId(),AuditTrail.Change.status(previous,next));
        return response(tenant);
    }

    @Transactional(readOnly = true)
    public List<OrganizationStatusEvent> history(UUID id) {
        tenant(id);
        return events.findByTenantIdOrderByCreatedAtDesc(id);
    }
}
