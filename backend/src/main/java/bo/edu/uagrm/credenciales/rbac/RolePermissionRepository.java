package bo.edu.uagrm.credenciales.rbac;
import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;
public interface RolePermissionRepository extends JpaRepository<RolePermission,UUID> {
 List<RolePermission> findByRoleId(UUID roleId);
 List<RolePermission> findByRoleIdIn(Collection<UUID> roleIds);
 @org.springframework.data.jpa.repository.Query("select distinct p.permissionCode from UserRole a join Role r on r.id=a.roleId and r.tenantId=a.tenantId join RolePermission p on p.roleId=r.id where a.tenantId=:tenant and a.userId=:user")
 Set<String> effectivePermissions(@org.springframework.data.repository.query.Param("tenant") UUID tenant,
                                  @org.springframework.data.repository.query.Param("user") UUID user);
 void deleteByRoleId(UUID roleId);
}
