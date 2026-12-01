package bo.edu.uagrm.credenciales.rbac;
import bo.edu.uagrm.credenciales.audit.*;
import static bo.edu.uagrm.credenciales.audit.AuditAction.*;
import static bo.edu.uagrm.credenciales.audit.AuditTrail.Resource.*;

import bo.edu.uagrm.credenciales.user.*;
import bo.edu.uagrm.credenciales.tenant.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.crypto.password.PasswordEncoder;
@Service @Transactional
public class AccessManagementService {
 private final AuditTrail audit; private final RoleRepository roles; private final RolePermissionRepository grants; private final UserRoleRepository assignments;
 private final AppUserRepository users; private final TenantRepository tenants; private final PasswordEncoder encoder;
 private final bo.edu.uagrm.credenciales.security.SessionRegistry sessions;
 public AccessManagementService(RoleRepository roles,RolePermissionRepository grants,UserRoleRepository assignments,AppUserRepository users,TenantRepository tenants,PasswordEncoder encoder,AuditTrail audit,bo.edu.uagrm.credenciales.security.SessionRegistry sessions){
 this.audit=audit;this.roles=roles;this.grants=grants;this.assignments=assignments;this.users=users;this.tenants=tenants;this.encoder=encoder;this.sessions=sessions;}
 private Role role(UUID tenant,UUID id){return roles.findByIdAndTenantId(id,tenant).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));}
 public List<AccessDtos.RoleResponse> roles(UUID tenant){
  var rows=roles.findByTenantIdOrderByName(tenant);if(rows.isEmpty())return List.of();
  Map<UUID,Set<String>> permissions=new HashMap<>();
  grants.findByRoleIdIn(rows.stream().map(Role::getId).toList()).forEach(g->permissions.computeIfAbsent(g.getRoleId(),key->new TreeSet<>()).add(g.getPermissionCode()));
  return rows.stream().map(r->new AccessDtos.RoleResponse(r.getId(),r.getName(),permissions.getOrDefault(r.getId(),Set.of()))).toList();
 }
 private AccessDtos.RoleResponse response(Role r){Set<String> p=new TreeSet<>();grants.findByRoleId(r.getId()).forEach(g->p.add(g.getPermissionCode()));return new AccessDtos.RoleResponse(r.getId(),r.getName(),p);}
 public AccessDtos.RoleResponse saveRole(UUID tenant,UUID id,AccessDtos.RoleRequest req){
  Role r=id==null?new Role(tenant,req.name().trim()):role(tenant,id);
  if(roles.existsByTenantIdAndNameIgnoreCaseAndIdNot(tenant,req.name().trim(),r.getId())) throw new IllegalArgumentException("Ya existe ese rol");
  Set<PermissionCode> before=new HashSet<>();grants.findByRoleId(r.getId()).forEach(g->before.add(PermissionCode.valueOf(g.getPermissionCode())));
  r.rename(req.name().trim());roles.saveAndFlush(r);grants.deleteByRoleId(r.getId());grants.flush();
  req.permissions().forEach(p->grants.save(new RolePermission(r.getId(),p.name())));audit.record(id==null?ROLE_CREATED:ROLE_UPDATED,tenant,ROLE,r.getId(),AuditTrail.Change.permissions(before,req.permissions()));return response(r);
 }
 public void deleteRole(UUID tenant,UUID id){Role r=role(tenant,id);assignments.deleteByRoleId(id);grants.deleteByRoleId(id);roles.delete(r);audit.record(ROLE_DELETED,tenant,ROLE,id);}
 public List<AccessDtos.UserResponse> users(UUID tenant){
  var rows=users.findByTenantId(tenant);if(rows.isEmpty())return List.of();
  Map<UUID,Set<UUID>> rolesByUser=new HashMap<>();
  assignments.findByTenantId(tenant).forEach(a->rolesByUser.computeIfAbsent(a.getUserId(),key->new HashSet<>()).add(a.getRoleId()));
  return rows.stream().map(u->new AccessDtos.UserResponse(u.getId(),u.getFullName(),u.getEmail(),u.isActive(),u.getRole().name(),rolesByUser.getOrDefault(u.getId(),Set.of()))).toList();
 }
 private AccessDtos.UserResponse response(AppUser u){Set<UUID> ids=new HashSet<>();assignments.findByTenantIdAndUserId(u.getTenant().getId(),u.getId()).forEach(a->ids.add(a.getRoleId()));return new AccessDtos.UserResponse(u.getId(),u.getFullName(),u.getEmail(),u.isActive(),u.getRole().name(),ids);}
 private void validateRoles(UUID tenant,Set<UUID> ids){ids.forEach(id->role(tenant,id));}
 private void assign(UUID tenant,AppUser user,Set<UUID> ids){
  assignments.deleteByTenantIdAndUserId(tenant,user.getId());assignments.flush();
  ids.forEach(id->assignments.save(new UserRole(tenant,user.getId(),id)));
 }
 public AccessDtos.UserResponse create(UUID tenant,AccessDtos.CreateUser req){
  validateRoles(tenant,req.roleIds());String email=req.email().trim().toLowerCase(Locale.ROOT);
  if(users.existsByTenantIdAndEmail(tenant,email))throw new IllegalArgumentException("Correo ya registrado");
  var user=new AppUser(tenants.findById(tenant).orElseThrow(),email,encoder.encode(req.password()),bo.edu.uagrm.credenciales.user.UserRole.CUSTOM);
  user.setFullName(req.fullName().trim());users.saveAndFlush(user);assign(tenant,user,req.roleIds());audit.record(USER_CREATED,tenant,USER,user.getId(),AuditTrail.Change.roles(Set.of(),req.roleIds()));return response(user);
 }
 private AppUser employee(UUID tenant,UUID id){var u=users.findByIdAndTenantId(id,tenant).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));
  if(u.getRole()!=bo.edu.uagrm.credenciales.user.UserRole.CUSTOM)throw new IllegalArgumentException("Solo se pueden modificar empleados con roles personalizados");return u;}
 public AccessDtos.UserResponse update(UUID tenant,UUID id,AccessDtos.UpdateUser req){var u=employee(tenant,id);Set<UUID> before=new HashSet<>();assignments.findByTenantIdAndUserId(tenant,id).forEach(a->before.add(a.getRoleId()));validateRoles(tenant,req.roleIds());u.setFullName(req.fullName().trim());assign(tenant,u,req.roleIds());audit.record(USER_ROLES_CHANGED,tenant,USER,id,AuditTrail.Change.roles(before,req.roleIds()));return response(u);}
 public void disable(UUID tenant,UUID id){var user=employee(tenant,id);sessions.revokeUser(id);if(user.isActive()){user.disable();audit.record(USER_DISABLED,tenant,USER,id);}}
 public void enable(UUID tenant,UUID id){var user=employee(tenant,id);if(!user.isActive()){sessions.revokeUser(id);user.enable();audit.record(USER_ENABLED,tenant,USER,id);}}
}
