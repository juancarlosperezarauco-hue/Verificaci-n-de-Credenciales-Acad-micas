package bo.edu.uagrm.credenciales.sharing;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.*;

public interface CredentialShareRepository extends JpaRepository<CredentialShare, UUID> {
    Page<CredentialShare> findByStudentId(UUID studentId, Pageable page);

    Optional<CredentialShare> findByIdAndStudentId(UUID id, UUID studentId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from CredentialShare s where s.id=:id and s.studentId=:student")
    Optional<CredentialShare> lockedOwner(@Param("id") UUID id, @Param("student") UUID student);

    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query(
            "select s from CredentialShare s where s.tokenHash=:hash and s.revokedAt is null and (s.expiresAt is null or s.expiresAt>:now)")
    Optional<CredentialShare> publicProof(@Param("hash") String hash, @Param("now") Instant now);

    @Query(
            "select count(s) from CredentialShare s where s.studentId=:student and s.revokedAt is null and (s.expiresAt is null or s.expiresAt>:now)")
    long activeCount(@Param("student") UUID student, @Param("now") Instant now);

    @Modifying(flushAutomatically = true)
    @Query(
            "update CredentialShare s set s.revokedAt=:now,s.version=s.version+1 where s.studentId=:student and s.revokedAt is null")
    int revokeForAccount(@Param("student") UUID student, @Param("now") Instant now);
}
