package bo.edu.uagrm.credenciales;

import bo.edu.uagrm.credenciales.storage.DocumentStoragePort;
import com.fasterxml.jackson.databind.*;
import com.lowagie.text.pdf.*;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest @AutoConfigureMockMvc @ActiveProfiles("test")
class TemplatePreviewIntegrationTests {
    @Autowired MockMvc mvc;@Autowired ObjectMapper json;@Autowired JdbcTemplate jdbc;@Autowired ApplicationContext context;
    @MockitoBean DocumentStoragePort storage;
    static final String PASSWORD="PreviewOnlyTest123!",API="/api/institution/templates";
    record Org(String token,String id,String slug){}
    JsonNode call(String path,String token,Object body,int expected)throws Exception{
        return json.readTree(mvc.perform(post(path).header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(body))).andExpect(status().is(expected)).andReturn().getResponse().getContentAsString());
    }
    Org org()throws Exception{
        String slug="preview-"+UUID.randomUUID();var result=call("/api/auth/register","",Map.of("organizationName","UAGRM — ENSAYO FICTICIO","organizationSlug",slug,"institutionType","UNIVERSIDAD","email",UUID.randomUUID()+"@example.test","password",PASSWORD),201);
        ApprovedOrganizationFixture.approve(result,context);return new Org(result.path("token").asText(),result.path("tenantId").asText(),slug);
    }
    Map<String,Object> template(String orientation){return new HashMap<>(Map.of("name","Certificado de muestra","credentialType","CERTIFICADO","heading","Certificado de participación","bodyText","Por haber completado {{programName}}, correspondiente a {{documentTitle}}. Institución: {{institutionName}}.","orientation",orientation));}
    Map<String,Object> input(String orientation){return new HashMap<>(Map.of("template",template(orientation),"studentName","Estudiante Ficticio María Álvarez Ñúñez","programName","Programa ficticio de innovación y educación","documentTitle","Actividad académica de muestra"));}
    MvcResult preview(String token,Object body,int expected)throws Exception{return mvc.perform(post(API+"/preview").header("Authorization","Bearer "+token).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(body))).andExpect(status().is(expected)).andReturn();}
    long count(String table){return jdbc.queryForObject("select count(*) from "+table,Long.class);}
    @Test void draftIsPrivateSinglePageAndDoesNotPersistOrStoreBusinessRecords()throws Exception{
        var institution=org();long templates=count("document_templates"),credentials=count("credentials");
        for(String orientation:List.of("LANDSCAPE","PORTRAIT")){
            var response=preview(institution.token,input(orientation),200).getResponse();
            assertEquals("application/pdf",response.getContentType());assertEquals("no-store",response.getHeader("Cache-Control"));assertTrue(response.getHeader("Content-Disposition").contains("sin-validez.pdf"));
            try(var reader=new PdfReader(response.getContentAsByteArray())){
                assertEquals(1,reader.getNumberOfPages());String text=new PdfTextExtractor(reader).getTextFromPage(1);
                assertTrue(text.contains("MUESTRA - SIN VALIDEZ"));assertTrue(text.contains("Álvarez"));assertTrue(text.contains("Ñúñez"));assertTrue(text.contains("UAGRM"));
                var page=reader.getPageSizeWithRotation(1);assertEquals(orientation.equals("LANDSCAPE"),page.getWidth()>page.getHeight());
                assertTrue(reader.getAcroFields().getSignatureNames().isEmpty());
            }
            var directory=java.nio.file.Path.of("target","pilot-pdf-samples");java.nio.file.Files.createDirectories(directory);
            java.nio.file.Files.write(directory.resolve("borrador-"+orientation.toLowerCase(Locale.ROOT)+".pdf"),response.getContentAsByteArray());
        }
        assertEquals(templates,count("document_templates"));assertEquals(credentials,count("credentials"));org.mockito.Mockito.verifyNoInteractions(storage);
    }
    @Test void longSpanishNamesAndActivitiesRemainCompleteInOnePage()throws Exception{
        var institution=org();var body=input("LANDSCAPE");String name="Estudiante Ficticio María del Carmen Álvarez Ñúñez de los Ángeles y del Río Martínez de la Sierra";
        body.put("studentName",name);body.put("programName","Programa de formación académica, investigación científica y actualización profesional para la comunidad educativa");
        try(var reader=new PdfReader(preview(institution.token,body,200).getResponse().getContentAsByteArray())){
            assertEquals(1,reader.getNumberOfPages());String text=new PdfTextExtractor(reader).getTextFromPage(1).replaceAll("\\s+"," ");
            assertTrue(text.contains(name));assertTrue(text.contains("actualización profesional"));assertTrue(text.contains("MUESTRA - SIN VALIDEZ"));
        }
    }
    @Test void allFiveDocumentTypesGenerateMarkedSamplesForInstitutionalReview()throws Exception{
        var institution=org();var headings=Map.of("CERTIFICADO","Certificado de participación","DIPLOMA","Diploma de aprobación","TITULO","Título académico","RECONOCIMIENTO","Reconocimiento","CONSTANCIA","Constancia académica");
        var folder=java.nio.file.Path.of("target","pilot-pdf-samples");java.nio.file.Files.createDirectories(folder);
        for(var entry:headings.entrySet()){
            String orientation=Set.of("TITULO","CONSTANCIA").contains(entry.getKey())?"PORTRAIT":"LANDSCAPE";
            var draft=template(orientation);draft.put("credentialType",entry.getKey());draft.put("heading",entry.getValue());var body=input(orientation);body.put("template",draft);
            byte[] bytes=preview(institution.token,body,200).getResponse().getContentAsByteArray();
            try(var reader=new PdfReader(bytes)){assertEquals(1,reader.getNumberOfPages());var text=new PdfTextExtractor(reader).getTextFromPage(1);assertTrue(text.contains(entry.getValue()));assertTrue(text.contains("MUESTRA - SIN VALIDEZ"));}
            java.nio.file.Files.write(folder.resolve("muestra-"+entry.getKey().toLowerCase(Locale.ROOT)+".pdf"),bytes);
        }
    }
    @Test void invalidVariablesOversizedContentAndUnboundedInputsAreRejectedWithoutSaving()throws Exception{
        var institution=org();long initial=count("document_templates");var body=input("LANDSCAPE");var template=template("LANDSCAPE");
        template.put("bodyText","{{privateKey}}");body.put("template",template);preview(institution.token,body,400);
        template.put("bodyText","Contenido académico extenso ".repeat(100));preview(institution.token,body,400);
        body=input("PORTRAIT");body.put("studentName","x".repeat(181));preview(institution.token,body,400);
        body=input("LANDSCAPE");body.put("template",null);preview(institution.token,body,400);
        assertEquals(initial,count("document_templates"));
    }
    @Test void draftCannotReferenceAnotherTenantOrBeRequestedByAStudent()throws Exception{
        var owner=org();var other=org();var saved=call(API,owner.token,template("LANDSCAPE"),201);
        var body=input("LANDSCAPE");var draft=template("LANDSCAPE");draft.put("previousVersionId",saved.path("id").asText());body.put("template",draft);
        preview(other.token,body,404);preview(owner.token,body,200);
        var student=call("/api/auth/student/register","",Map.of("email",UUID.randomUUID()+"@example.test","password",PASSWORD),201);
        preview(student.path("token").asText(),input("LANDSCAPE"),403);preview("",input("LANDSCAPE"),401);
    }
    @Test void savedPreviewKeepsItsContractAndPublishedVersionUnchanged()throws Exception{
        var owner=org();var saved=call(API,owner.token,template("PORTRAIT"),201);String id=saved.path("id").asText();
        var original=jdbc.queryForObject("select body_text from document_templates where id=?",String.class,UUID.fromString(id));
        var body=input("LANDSCAPE");var edited=template("LANDSCAPE");edited.put("previousVersionId",id);edited.put("bodyText","Borrador distinto, sin guardar.");body.put("template",edited);preview(owner.token,body,200);
        mvc.perform(get(API+"/"+id+"/preview").header("Authorization","Bearer "+owner.token)).andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store")).andExpect(content().contentType("application/pdf"));
        assertEquals(original,jdbc.queryForObject("select body_text from document_templates where id=?",String.class,UUID.fromString(id)));
        assertEquals(1,jdbc.queryForObject("select count(*) from document_templates where tenant_id=?",Integer.class,UUID.fromString(owner.id)));
    }
}
