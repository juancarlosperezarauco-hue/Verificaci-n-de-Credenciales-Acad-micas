package bo.edu.uagrm.credenciales.integrations;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.*;

public interface IpfsArchiveRepository extends JpaRepository<IpfsArchive, UUID> {
    Optional<IpfsArchive> findByIdAndTenantId(UUID id, UUID tenantId);
}
