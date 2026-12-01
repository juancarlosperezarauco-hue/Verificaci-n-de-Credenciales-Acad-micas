package bo.edu.uagrm.credenciales.platform;
import bo.edu.uagrm.credenciales.security.*;
import bo.edu.uagrm.credenciales.user.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
@RestController
public class PlatformController {
 private final PlatformService service;private final AppUserRepository users;private final PasswordEncoder encoder;private final MfaService mfa;
 public PlatformController(PlatformService service,AppUserRepository users,PasswordEncoder encoder,MfaService mfa){this.service=service;this.users=users;this.encoder=encoder;this.mfa=mfa;}
 public record Login(@NotBlank @Email String email,@NotBlank String password){}
 public record StatusChange(@NotNull OrganizationStatus status,@NotBlank @Size(max=500) String reason){}
 @PostMapping("/api/auth/platform/login")
 public bo.edu.uagrm.credenciales.auth.AuthDtos.LoginResult login(@Valid @RequestBody Login req){
  var user=users.findByTenantIsNullAndEmail(req.email().trim().toLowerCase(Locale.ROOT)).filter(u->u.getRole()==UserRole.SUPER_ADMIN&&u.isActive())
    .orElseThrow(()->new BadCredentialsException("Credenciales inválidas"));
  if(!encoder.matches(req.password(),user.getPasswordHash()))throw new BadCredentialsException("Credenciales inválidas");
  return mfa.beginLogin(user,UserPrincipal.from(user));
 }
 @GetMapping("/api/platform/organizations") @PreAuthorize("hasRole('SUPER_ADMIN')")
 public List<PlatformService.Organization> list(){return service.list();}
 @GetMapping("/api/platform/organizations/page") @PreAuthorize("hasRole('SUPER_ADMIN')")
 public PlatformService.OrganizationPage page(@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="10") int size,
   @RequestParam(defaultValue="") String q,@RequestParam(required=false) OrganizationStatus status){return service.page(page,size,q,status);}
 @GetMapping("/api/institution/status") @PreAuthorize("hasAuthority('ORGANIZATION_VIEW')")
 public PlatformService.Organization own(@AuthenticationPrincipal UserPrincipal p){return service.get(p.tenantId());}
 @PostMapping("/api/institution/submit-review") @PreAuthorize("hasAnyRole('ADMIN','TENANT_ADMIN') and hasAuthority('ORGANIZATION_UPDATE')")
 public PlatformService.Organization submitReview(@AuthenticationPrincipal UserPrincipal p){return service.submitReview(p.tenantId(),p.userId());}
 @GetMapping("/api/platform/organizations/{id}") @PreAuthorize("hasRole('SUPER_ADMIN')")
 public PlatformService.Organization get(@PathVariable UUID id){return service.get(id);}
 @PatchMapping("/api/platform/organizations/{id}/status") @PreAuthorize("hasRole('SUPER_ADMIN')")
 public PlatformService.Organization status(@AuthenticationPrincipal UserPrincipal p,@PathVariable UUID id,@Valid @RequestBody StatusChange req){return service.change(id,p.userId(),req.status(),req.reason());}
 @GetMapping("/api/platform/organizations/{id}/history") @PreAuthorize("hasRole('SUPER_ADMIN')")
 public List<OrganizationStatusEvent> history(@PathVariable UUID id){return service.history(id);}
}
