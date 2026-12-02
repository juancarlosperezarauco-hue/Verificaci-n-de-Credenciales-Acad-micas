package bo.edu.uagrm.credenciales.security;

import jakarta.persistence.*;

import org.springframework.data.jpa.repository.*;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.*;

@Entity
@Table(name = "platform_access_control")
class PlatformAccessControl {
    @Id Integer id;
}

interface PlatformAccessControlRepository extends JpaRepository<PlatformAccessControl, Integer> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from PlatformAccessControl c where c.id=1")
    Optional<PlatformAccessControl> locked();
}

interface PlatformAdminInvitationRepository extends JpaRepository<PlatformAdminInvitation, UUID> {
    Optional<PlatformAdminInvitation> findByUserId(UUID userId);

    List<PlatformAdminInvitation> findByUserIdIn(Collection<UUID> userIds);

    @Query("select i.userId from PlatformAdminInvitation i where i.id=:id and i.tokenHash=:hash")
    Optional<UUID> owner(@Param("id") UUID id, @Param("hash") String hash);

    @Query("select i.userId from PlatformAdminInvitation i where i.id=:id")
    Optional<UUID> owner(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from PlatformAdminInvitation i where i.id=:id")
    Optional<PlatformAdminInvitation> locked(@Param("id") UUID id);
}
