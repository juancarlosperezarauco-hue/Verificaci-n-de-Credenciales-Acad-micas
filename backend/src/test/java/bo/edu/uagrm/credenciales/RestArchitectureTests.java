package bo.edu.uagrm.credenciales;
import static org.junit.jupiter.api.Assertions.*;
import bo.edu.uagrm.credenciales.storage.DocumentStoragePort;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.core.annotation.AnnotationUtils;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.springframework.web.servlet.view.xslt.XsltViewResolver;

@SpringBootTest @ActiveProfiles("test")
class RestArchitectureTests {
 @Autowired @Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping mapping;
 @Autowired ApplicationContext context;
 @MockitoBean DocumentStoragePort storage;
 @Test void conditionalSpringAdvisoriesDoNotMatchApplicationViewOrSseArchitecture(){
  assertTrue(context.getBeansOfType(XsltViewResolver.class).isEmpty());
  var handlers=mapping.getHandlerMethods().values().stream().filter(h->h.getBeanType().getName().startsWith("bo.edu.uagrm.credenciales.")).toList();
  assertFalse(handlers.isEmpty());
  for(var handler:handlers){
   assertNotNull(AnnotationUtils.findAnnotation(handler.getBeanType(),RestController.class),handler.toString());
   String returns=handler.getMethod().getGenericReturnType().getTypeName();
   for(String unsafe:new String[]{"XsltView","SseEmitter","ResponseBodyEmitter","FragmentsRendering","ModelAndView"})assertFalse(returns.contains(unsafe),handler.toString());
  }
 }
}
