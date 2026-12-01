package bo.edu.uagrm.credenciales.security;
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.*;

class JsonBodyLimitTests {
 @Test void rejectsChunkedOversizedJsonWithoutForwardingIt()throws Exception{
  var request=new MockHttpServletRequest("POST","/api/access/roles"){
   @Override public long getContentLengthLong(){return -1;}
  };
  request.setContentType("application/json");request.setContent(new byte[JsonBodyLimitFilter.MAX_BYTES+1]);
  var response=new MockHttpServletResponse();var chain=new MockFilterChain();new JsonBodyLimitFilter().doFilter(request,response,chain);
  assertEquals(413,response.getStatus());assertNull(chain.getRequest());
 }
 @Test void preservesJsonBytesAndDoesNotConsumeMultipart()throws Exception{
  var request=new MockHttpServletRequest("POST","/api/access/users");request.setContentType("application/json; charset=UTF-8");
  byte[] bytes="{\"fullName\":\"José\"}".getBytes(java.nio.charset.StandardCharsets.UTF_8);request.setContent(bytes);
  var chain=new MockFilterChain();new JsonBodyLimitFilter().doFilter(request,new MockHttpServletResponse(),chain);
  assertArrayEquals(bytes,chain.getRequest().getInputStream().readAllBytes());
  var upload=new MockHttpServletRequest("POST","/api/me/identity-verifications");upload.setContentType("multipart/form-data; boundary=test");upload.setContent(new byte[200000]);
  var multipart=new MockFilterChain();new JsonBodyLimitFilter().doFilter(upload,new MockHttpServletResponse(),multipart);assertSame(upload,multipart.getRequest());
 }
}
