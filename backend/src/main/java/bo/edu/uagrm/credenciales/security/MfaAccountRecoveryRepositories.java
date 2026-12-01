package bo.edu.uagrm.credenciales.security;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

interface MfaAccountRecoveryRepository extends JpaRepository<MfaAccountRecovery,UUID> {
    @Query("select r.userId from MfaAccountRecovery r where r.id=:id and r.tokenHash=:hash")
    Optional<UUID> owner(@Param("id") UUID id,@Param("hash") String hash);
    @Query("select r.userId from MfaAccountRecovery r where r.id=:id")
    Optional<UUID> owner(@Param("id") UUID id);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from MfaAccountRecovery r where r.id=:id")
    Optional<MfaAccountRecovery> locked(@Param("id") UUID id);
    long countByUserIdAndCreatedAtAfter(UUID userId,Instant since);
    List<MfaAccountRecovery> findByUserIdAndStatusIn(UUID userId,Collection<MfaAccountRecovery.Status> statuses);
}
interface MfaAccountRecoveryReviewRepository extends JpaRepository<MfaAccountRecoveryReview,UUID> {
    List<MfaAccountRecoveryReview> findByRequestId(UUID requestId);
    List<MfaAccountRecoveryReview> findByRequestIdIn(Collection<UUID> ids);
    boolean existsByRequestIdAndReviewerId(UUID requestId,UUID reviewerId);
    @Modifying @Query("delete from MfaAccountRecoveryReview r where r.requestId in :ids")
    int deleteForRequests(@Param("ids") Collection<UUID> ids);
}
