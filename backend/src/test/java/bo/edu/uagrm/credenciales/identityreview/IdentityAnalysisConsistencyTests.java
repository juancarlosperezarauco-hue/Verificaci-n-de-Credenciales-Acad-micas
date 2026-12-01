package bo.edu.uagrm.credenciales.identityreview;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import bo.edu.uagrm.credenciales.audit.AuditTrail;
import bo.edu.uagrm.credenciales.security.UserPrincipal;
import bo.edu.uagrm.credenciales.user.UserRole;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.web.server.ResponseStatusException;

class IdentityAnalysisConsistencyTests {
 @Test void refusesAResultIfIdentitySharingOrProfileChangesDuringRemoteAnalysis()throws Exception{
  var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
  server.createContext("/identity-analysis",exchange->{
   exchange.getRequestBody().readAllBytes();byte[] body="{\"text\":\"fictitious OCR\",\"confidence\":0.8,\"signals\":[],\"human_review_required\":true,\"engine\":\"tesseract\"}".getBytes();
   exchange.getResponseHeaders().set("Content-Type","application/json");exchange.sendResponseHeaders(200,body.length);exchange.getResponseBody().write(body);exchange.close();
  });server.start();
  try{
   var review=mock(IdentityReviewService.class);var audit=mock(AuditTrail.class);var manager=mock(PlatformTransactionManager.class);
   when(manager.getTransaction(any())).thenAnswer(call->new SimpleTransactionStatus());
   var p=new UserPrincipal(UUID.randomUUID(),UUID.randomUUID(),"review@example.test","",UserRole.CUSTOM,true);
   var snapshot=new IdentityReviewDtos.Snapshot("Fictitious","BO","CI","TEST",LocalDate.of(2000,1,1),"Santa Cruz");
   var id=UUID.randomUUID();var student=UUID.randomUUID();
   var original=new IdentityReviewDtos.Item(id,student,p.tenantId(),"Test","IN_REVIEW","IN_REVIEW",snapshot,false,true,false,Instant.now(),null,null,null,true);
   var withdrawn=new IdentityReviewDtos.Item(id,student,p.tenantId(),"Test","WITHDRAWN","WITHDRAWN",snapshot,false,false,false,Instant.now(),null,Instant.now(),null,false);
   when(review.detail(p,id)).thenReturn(original,withdrawn,original,original);
   when(review.institutionFile(eq(p),eq(id),anyString())).thenReturn(new byte[]{1,2,3});
   var service=new IdentityAnalysisService(review,audit,manager,"http://127.0.0.1:"+server.getAddress().getPort(),"fictitious-service-token-at-least-32-bytes",true);
   assertEquals(409,assertThrows(ResponseStatusException.class,()->service.analyze(p,id)).getStatusCode().value());verifyNoInteractions(audit);
   assertTrue(service.analyze(p,id).humanReviewRequired());verify(audit,times(1)).record(any(),eq(p.tenantId()),any(),eq(id));
  }finally{server.stop(0);}
 }
}
