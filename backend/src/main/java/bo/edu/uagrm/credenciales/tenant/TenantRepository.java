package bo.edu.uagrm.credenciales.tenant;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TenantRepository extends JpaRepository<Tenant, UUID>, org.springframework.data.jpa.repository.JpaSpecificationExecutor<Tenant> {
    interface Counts { long getTotal(); long getActive(); long getPendingReview(); }
    @org.springframework.data.jpa.repository.Query("select count(t) as total, coalesce(sum(case when t.active=true then 1 else 0 end),0) as active, coalesce(sum(case when g.status=bo.edu.uagrm.credenciales.platform.OrganizationStatus.PENDING_REVIEW then 1 else 0 end),0) as pendingReview from Tenant t left join OrganizationGovernance g on g.tenantId=t.id")
    Counts platformCounts();
    Optional<Tenant> findBySlug(String slug);
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select t from Tenant t where t.id = :id")
    Optional<Tenant> findLockedById(@org.springframework.data.repository.query.Param("id") UUID id);
}

