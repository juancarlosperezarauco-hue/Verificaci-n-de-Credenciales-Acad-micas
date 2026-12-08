package bo.edu.uagrm.credenciales.integrations;

import bo.edu.uagrm.credenciales.blockchain.AnchorProcessor;
import bo.edu.uagrm.credenciales.credential.*;
import bo.edu.uagrm.credenciales.shared.TenantAccess;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import org.springframework.http.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/public")
public class PublicEvidenceController {
    private final CredentialRepository credentials;
    private final CredentialVerificationService verification;
    private final PortableCredentialService portable;
    private final AnchorProcessor anchors;

    public PublicEvidenceController(
            CredentialRepository credentials,
            CredentialVerificationService verification,
            PortableCredentialService portable,
            AnchorProcessor anchors) {
        this.credentials = credentials;
        this.verification = verification;
        this.portable = portable;
        this.anchors = anchors;
    }

    private static <T> ResponseEntity<T> noStore(T body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }

    @GetMapping("/credentials/{code}/anchor")
    @Transactional(readOnly = true)
    public ResponseEntity<AnchorProcessor.Evidence> anchor(@PathVariable String code) {
        verification.verify(code);
        var c =
                credentials
                        .findByVerificationCode(code)
                        .filter(row -> row.getStatus() != CredentialStatus.DRAFT)
                        .orElseThrow(TenantAccess::missing);
        return noStore(anchors.status(c.getTenant().getId(), c.getId()));
    }

    @GetMapping("/portable/keys")
    public ResponseEntity<Map<String, Object>> keys() {
        return noStore(portable.keys());
    }

    public record Verify(@NotBlank @Size(max = 16384) String credential) {}

    @PostMapping("/portable/verify")
    public ResponseEntity<PortableCredentialService.Check> verify(
            @Valid @RequestBody Verify request) {
        return noStore(portable.verify(request.credential()));
    }

    @GetMapping("/portable/status/{code}")
    public ResponseEntity<Map<String, Object>> status(@PathVariable String code) {
        var view = verification.verify(code);
        return noStore(
                Map.of(
                        "type",
                        "RegistryCredentialStatus",
                        "status",
                        view.status().name(),
                        "issuerStatus",
                        view.issuerStatus(),
                        "replaced",
                        view.replacedByCode() != null));
    }
}
