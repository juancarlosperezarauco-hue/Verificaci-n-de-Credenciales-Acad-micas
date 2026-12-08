package bo.edu.uagrm.credenciales.blockchain;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.*;

public interface AnchorTaskRepository extends JpaRepository<AnchorTask, UUID> {
    Optional<AnchorTask> findByIdAndTenantId(UUID id, UUID tenantId);

    Optional<AnchorTask> findFirstByStateAndNextAttemptAtLessThanEqualOrderByCreatedAtAsc(
            String state, Instant now);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from AnchorTask a where a.id=:id")
    Optional<AnchorTask> lock(@Param("id") UUID id);
}
