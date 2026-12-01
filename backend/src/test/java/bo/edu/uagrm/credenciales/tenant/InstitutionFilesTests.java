package bo.edu.uagrm.credenciales.tenant;
import static org.junit.jupiter.api.Assertions.*;
import bo.edu.uagrm.credenciales.credential.PdfSafety;
import bo.edu.uagrm.credenciales.shared.ImageWorkBudget;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.Base64;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

class InstitutionFilesTests {
 private final InstitutionFiles files=new InstitutionFiles(new PdfSafety(),new ImageWorkBudget());
 @Test void rejectsMimeSpoofingAndMalformedPdf(){
  assertThrows(IllegalArgumentException.class,()->files.logo(new MockMultipartFile("file","logo.png","image/png","<script>bad</script>".getBytes())));
  assertThrows(IllegalArgumentException.class,()->files.evidence(new MockMultipartFile("file","file.pdf","application/pdf","%PDF-incomplete".getBytes())));
 }
 @Test void createsBoundedPngLogosWithSafeNames()throws Exception{
  var input=new ByteArrayOutputStream();var image=new BufferedImage(1200,400,BufferedImage.TYPE_INT_RGB);ImageIO.write(image,"png",input);image.flush();
  var result=files.logo(new MockMultipartFile("file","../../logo.png","image/png",input.toByteArray()));
  var output=ImageIO.read(new ByteArrayInputStream(result.bytes()));assertEquals(512,output.getWidth());assertEquals(171,output.getHeight());
  assertEquals("logo.png",result.name());assertEquals("image/png",result.contentType());output.flush();
 }
 @Test void preservesTheExistingWebpInputFormat()throws Exception{
  byte[] webp=Base64.getDecoder().decode("UklGRiIAAABXRUJQVlA4IBYAAAAwAQCdASoBAAEADsD+JaQAA3AAAAAA");
  var result=files.logo(new MockMultipartFile("file","logo.webp","image/webp",webp));
  assertEquals("logo.png",result.name());assertNotNull(ImageIO.read(new ByteArrayInputStream(result.bytes())));
 }
 @Test void boundsImageWorkInsteadOfAllowingAnUnboundedDecodeQueue(){
  var budget=new ImageWorkBudget();try(var first=budget.enter()){
   assertEquals(429,assertThrows(ResponseStatusException.class,budget::enter).getStatusCode().value());
  }
  assertDoesNotThrow(()->{try(var next=budget.enter()) {}});
 }
}
