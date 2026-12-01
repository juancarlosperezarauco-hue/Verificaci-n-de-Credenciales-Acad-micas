package bo.edu.uagrm.credenciales.platform;
import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;
public interface StatusEventRepository extends JpaRepository<OrganizationStatusEvent,UUID>{
 List<OrganizationStatusEvent> findByTenantIdOrderByCreatedAtDesc(UUID tenantId);
 Optional<OrganizationStatusEvent> findFirstByTenantIdOrderByCreatedAtDesc(UUID tenantId);
 @org.springframework.data.jpa.repository.Query("select e from OrganizationStatusEvent e where e.tenantId in :tenants and e.createdAt=(select max(n.createdAt) from OrganizationStatusEvent n where n.tenantId=e.tenantId) order by e.id desc")
 List<OrganizationStatusEvent> latestForTenants(@org.springframework.data.repository.query.Param("tenants") Collection<UUID> tenants);
}
