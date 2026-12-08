package bo.edu.uagrm.credenciales.integrations;

import bo.edu.uagrm.credenciales.blockchain.*;
import bo.edu.uagrm.credenciales.credential.*;
import bo.edu.uagrm.credenciales.security.UserPrincipal;
import bo.edu.uagrm.credenciales.shared.*;

import jakarta.validation.Valid;

import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api")
public class CredentialIntegrationController {
    private final CredentialRepository credentials;
    private final TenantAccess access;
    private final AnchorProcessor anchors;
    private final BlockchainAnchorPort anchorPort;
    private final IpfsArchiveService ipfs;
    private final PortableCredentialService portable;
    private final AcademicCheckService checks;
    private final AcademicSourceService source;
    private final IntegrationSettings settings;

    public CredentialIntegrationController(
            CredentialRepository credentials,
            TenantAccess access,
            AnchorProcessor anchors,
            BlockchainAnchorPort anchorPort,
            IpfsArchiveService ipfs,
            PortableCredentialService portable,
            AcademicCheckService checks,
            AcademicSourceService source,
            IntegrationSettings settings) {
        this.credentials = credentials;
        this.access = access;
        this.anchors = anchors;
        this.anchorPort = anchorPort;
        this.ipfs = ipfs;
        this.portable = portable;
        this.checks = checks;
        this.source = source;
        this.settings = settings;
    }

    private Credential owned(UserPrincipal p, UUID id, String permission, boolean lock) {
        UUID tenant = access.require(p, permission);
        return (lock
                        ? credentials.findLockedByIdAndTenantId(id, tenant)
                        : credentials.findByIdAndTenantId(id, tenant))
                .orElseThrow(TenantAccess::missing);
    }

    private static <T> ResponseEntity<T> noStore(T body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }

    public record Status(
            boolean blockchain,
            boolean ipfs,
            boolean portable,
            boolean institutionalSource,
            boolean redis,
            boolean statisticalAnalysis) {}

    @GetMapping("/integrations/status")
    @PreAuthorize("hasAuthority('CREDENTIAL_VIEW')")
    public ResponseEntity<Status> status(@AuthenticationPrincipal UserPrincipal p) {
        UUID tenant = access.require(p, "CREDENTIAL_VIEW");
        return noStore(
                new Status(
                        settings.enabled("blockchain"),
                        settings.enabled("ipfs"),
                        portable.configured(),
                        settings.enabled("informix")
                                && tenant.toString().equals(settings.get("informix.tenant-id")),
                        settings.enabled("redis"),
                        settings.enabled("anomaly")));
    }

    public record Evidence(AnchorProcessor.Evidence anchor, IpfsArchiveService.Status archive) {}

    @GetMapping("/credentials/{id}/evidence")
    @PreAuthorize("hasAuthority('CREDENTIAL_VIEW')")
    @Transactional(readOnly = true)
    public ResponseEntity<Evidence> evidence(
            @AuthenticationPrincipal UserPrincipal p, @PathVariable UUID id) {
        var c = owned(p, id, "CREDENTIAL_VIEW", false);
        return noStore(
                new Evidence(
                        anchors.status(p.tenantId(), c.getId()),
                        ipfs.status(p.tenantId(), c.getId())));
    }

    @PostMapping("/credentials/{id}/anchor")
    @PreAuthorize("hasAuthority('CREDENTIAL_ISSUE')")
    @Transactional
    public ResponseEntity<AnchorProcessor.Evidence> anchor(
            @AuthenticationPrincipal UserPrincipal p, @PathVariable UUID id) {
        var c = owned(p, id, "CREDENTIAL_ISSUE", true);
        if (!settings.enabled("blockchain")) throw IntegrationHttp.unavailable();
        if (c.getStatus() != CredentialStatus.ISSUED || c.getReplacedById() != null)
            throw new IllegalArgumentException("Solo documentos emitidos vigentes.");
        anchorPort.anchor(p.tenantId(), c.getId(), c.getDocumentHash());
        return noStore(anchors.status(p.tenantId(), c.getId()));
    }

    @PostMapping("/credentials/{id}/archive")
    @PreAuthorize("hasAuthority('CREDENTIAL_CREATE')")
    @Transactional
    public ResponseEntity<IpfsArchiveService.Status> archive(
            @AuthenticationPrincipal UserPrincipal p, @PathVariable UUID id) {
        return noStore(ipfs.archive(owned(p, id, "CREDENTIAL_CREATE", true)));
    }

    @GetMapping("/credentials/{id}/archive")
    @PreAuthorize("hasAuthority('CREDENTIAL_VIEW')")
    @Transactional
    public ResponseEntity<byte[]> archived(
            @AuthenticationPrincipal UserPrincipal p, @PathVariable UUID id) {
        var c = owned(p, id, "CREDENTIAL_VIEW", false);
        return PrivateDownloads.of(
                new CredentialDtos.StoredDocument(
                        ipfs.read(c), "application/pdf", c.getDocumentName()));
    }

    @GetMapping("/credentials/{id}/portable")
    @PreAuthorize("hasAuthority('CREDENTIAL_VIEW')")
    @Transactional
    public ResponseEntity<byte[]> portable(
            @AuthenticationPrincipal UserPrincipal p, @PathVariable UUID id) {
        var c = owned(p, id, "CREDENTIAL_VIEW", false);
        return PrivateDownloads.of(
                new CredentialDtos.StoredDocument(
                        portable.export(c), "application/vc+jwt", "credencial.vc.jwt"));
    }

    @GetMapping("/me/credentials/{id}/portable")
    @PreAuthorize("hasRole('STUDENT')")
    @Transactional
    public ResponseEntity<byte[]> personalPortable(
            @AuthenticationPrincipal UserPrincipal p, @PathVariable UUID id) {
        access.own(p.userId(), false);
        var c =
                credentials
                        .findById(id)
                        .filter(row ->
                                row.getStudentAccount() != null
                                        && row.getStudentAccount().getId().equals(p.userId())
                                        && row.getStatus() != CredentialStatus.DRAFT)
                        .orElseThrow(TenantAccess::missing);
        return PrivateDownloads.of(
                new CredentialDtos.StoredDocument(
                        portable.export(c), "application/vc+jwt", "credencial.vc.jwt"));
    }

    @PostMapping("/credentials/{id}/academic-check")
    @PreAuthorize("hasAuthority('CREDENTIAL_CREATE')")
    @Transactional
    public ResponseEntity<AcademicCheckService.Assessment> assess(
            @AuthenticationPrincipal UserPrincipal p,
            @PathVariable UUID id,
            @Valid @RequestBody AcademicCheckService.Facts facts) {
        return noStore(checks.assess(owned(p, id, "CREDENTIAL_CREATE", false), facts));
    }

    public record SourceOptions(boolean refresh) {}

    @PostMapping("/institution/students/{id}/academic-source")
    @PreAuthorize("hasAuthority('STUDENT_VIEW')")
    public ResponseEntity<AcademicSourceService.Snapshot> source(
            @AuthenticationPrincipal UserPrincipal p,
            @PathVariable UUID id,
            @RequestBody SourceOptions options) {
        return noStore(source.lookup(access.require(p, "STUDENT_VIEW"), id, options.refresh()));
    }
}
