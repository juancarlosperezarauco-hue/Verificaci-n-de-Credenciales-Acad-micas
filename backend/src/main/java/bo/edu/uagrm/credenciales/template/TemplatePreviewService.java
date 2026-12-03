package bo.edu.uagrm.credenciales.template;

import bo.edu.uagrm.credenciales.credential.*;
import bo.edu.uagrm.credenciales.identity.StudentAccount;
import bo.edu.uagrm.credenciales.security.UserPrincipal;
import bo.edu.uagrm.credenciales.shared.TenantAccess;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service @Transactional(readOnly=true)
public class TemplatePreviewService {
    public record Input(@NotNull @Valid TemplateService.Input template,
            @NotBlank @Size(max=180) String studentName,
            @NotBlank @Size(max=180) String programName,
            @NotBlank @Size(max=220) String documentTitle) {
        @Override public String toString(){return "TemplatePreviewInput[redacted]";}
    }
    private final TemplateService templates;
    private final TenantAccess access;
    private final CredentialPdfService pdf;
    public TemplatePreviewService(TemplateService templates,TenantAccess access,CredentialPdfService pdf){
        this.templates=templates;this.access=access;this.pdf=pdf;
    }
    public byte[] draft(UserPrincipal actor,Input input){
        var template=templates.draft(actor,input.template());
        var tenant=access.active(access.require(actor,"TEMPLATE_MANAGE"));
        var sample=new StudentAccount(input.studentName().strip(),"BO","CI","MUESTRA",LocalDate.of(2000,1,1),"Muestra","muestra@example.invalid","unused");
        var credential=new Credential(tenant,sample,template.getCredentialType(),input.documentTitle().strip());
        credential.prepareVerificationCode("MUESTRA-SIN-VALIDEZ");
        return pdf.generate(credential,template,input.programName().strip(),true);
    }
}
