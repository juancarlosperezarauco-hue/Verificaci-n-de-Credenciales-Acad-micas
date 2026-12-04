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

@SpringBootTest
@org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
@ActiveProfiles("test")
class RestArchitectureTests {
    @Autowired org.springframework.test.web.servlet.MockMvc mvc;

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    RequestMappingHandlerMapping mapping;

    @Autowired ApplicationContext context;
    @MockitoBean DocumentStoragePort storage;

    @Test
    void conditionalSpringAdvisoriesDoNotMatchApplicationViewOrSseArchitecture() {
        assertTrue(context.getBeansOfType(XsltViewResolver.class).isEmpty());
        var handlers =
                mapping.getHandlerMethods().values().stream()
                        .filter(h ->
                                h.getBeanType().getName().startsWith("bo.edu.uagrm.credenciales."))
                        .toList();
        assertFalse(handlers.isEmpty());
        for (var handler : handlers) {
            assertNotNull(
                    AnnotationUtils.findAnnotation(handler.getBeanType(), RestController.class),
                    handler.toString());
            String returns = handler.getMethod().getGenericReturnType().getTypeName();
            for (String unsafe :
                    new String[] {
                        "XsltView",
                        "SseEmitter",
                        "ResponseBodyEmitter",
                        "FragmentsRendering",
                        "ModelAndView"
                    }) assertFalse(returns.contains(unsafe), handler.toString());
        }
    }

    @Test
    void applicationBytecodeDoesNotUseHtmlEscapedErrorViews() throws Exception {
        var root = java.nio.file.Path.of("target/classes/bo/edu/uagrm/credenciales");
        assertTrue(java.nio.file.Files.isDirectory(root));
        try (var paths = java.nio.file.Files.walk(root)) {
            for (var path : paths.filter(p -> p.toString().endsWith(".class")).toList()) {
                String constants =
                        new String(
                                java.nio.file.Files.readAllBytes(path),
                                java.nio.charset.StandardCharsets.ISO_8859_1);
                for (String excluded :
                        new String[] {
                            "org/springframework/web/bind/EscapedErrors",
                            "org/springframework/web/servlet/support/BindStatus",
                            "org/springframework/web/servlet/support/RequestContext",
                            "org/springframework/web/servlet/tags/"
                        }) assertFalse(constants.contains(excluded), path.toString());
            }
        }
    }

    @Test
    void validationErrorsRemainJsonWithNoHtmlRendering() throws Exception {
        var response =
                mvc.perform(
                                org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                                        .post("/api/auth/student/register")
                                        .contentType(
                                                org.springframework.http.MediaType.APPLICATION_JSON)
                                        .accept(org.springframework.http.MediaType.APPLICATION_JSON)
                                        .content(
                                                "{\"email\":\"<img src=x onerror=alert(1)>\",\"password\":\"TestFixturePassword123!\"}"))
                        .andExpect(
                                org.springframework.test.web.servlet.result.MockMvcResultMatchers
                                        .status()
                                        .isBadRequest())
                        .andExpect(
                                org.springframework.test.web.servlet.result.MockMvcResultMatchers
                                        .content()
                                        .contentTypeCompatibleWith(
                                                org.springframework.http.MediaType
                                                        .APPLICATION_JSON))
                        .andReturn()
                        .getResponse();
        assertFalse(response.getContentAsString().contains("<img"));
    }
}
