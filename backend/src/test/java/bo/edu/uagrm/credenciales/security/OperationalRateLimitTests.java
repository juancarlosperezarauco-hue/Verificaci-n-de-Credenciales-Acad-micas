package bo.edu.uagrm.credenciales.security;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.mock.web.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import bo.edu.uagrm.credenciales.user.UserRole;

class OperationalRateLimitTests {
    private final AuthRateLimiter limiter=mock(AuthRateLimiter.class);
    private final OperationalRateLimitFilter filter=new OperationalRateLimitFilter(limiter);
    private final UUID tenant=UUID.randomUUID();
    @AfterEach void clear(){SecurityContextHolder.clearContext();}
    private void authenticate(Set<String> permissions){
        var principal=new UserPrincipal(UUID.randomUUID(),tenant,"worker@example.test","",UserRole.CUSTOM,true,permissions);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(principal,null,principal.getAuthorities()));
    }
    @Test void enforcesTenantBudgetWithRetryAfterForAuthorizedExports()throws Exception{
        authenticate(Set.of("REPORT_VIEW"));when(limiter.enabled()).thenReturn(true);
        when(limiter.take(eq("report-export:user"),anyString(),eq(10),eq(60))).thenReturn(new AuthRateLimiter.Decision(true,1));
        when(limiter.take("report-export:tenant",tenant.toString(),30,60)).thenReturn(new AuthRateLimiter.Decision(false,17));
        var response=new MockHttpServletResponse();var chain=new MockFilterChain();
        filter.doFilter(new MockHttpServletRequest("GET","/api/institution/reports/credentials.xlsx"),response,chain);
        assertEquals(429,response.getStatus());assertEquals("17",response.getHeader("Retry-After"));assertNull(chain.getRequest());
    }
    @Test void unauthorizedTrafficCannotSpendAnotherUsersTenantBudget()throws Exception{
        authenticate(Set.of());when(limiter.enabled()).thenReturn(true);var chain=new MockFilterChain();
        filter.doFilter(new MockHttpServletRequest("GET","/api/institution/reports/credentials.pdf"),new MockHttpServletResponse(),chain);
        assertNotNull(chain.getRequest());verify(limiter,never()).take(anyString(),anyString(),anyInt(),anyInt());
    }
    @Test void ordinaryPagedReadsDoNotAddRateLimitDatabaseQueries()throws Exception{
        authenticate(Set.of("REPORT_VIEW"));when(limiter.enabled()).thenReturn(true);
        filter.doFilter(new MockHttpServletRequest("GET","/api/institution/reports/credentials"),new MockHttpServletResponse(),new MockFilterChain());
        verify(limiter,never()).take(anyString(),anyString(),anyInt(),anyInt());
    }
    @Test void savedAndDraftPreviewsShareTheSameUserBudget()throws Exception{
        authenticate(Set.of("TEMPLATE_MANAGE","TEMPLATE_VIEW"));when(limiter.enabled()).thenReturn(true);
        when(limiter.take(eq("template-preview:user"),anyString(),eq(15),eq(60))).thenReturn(new AuthRateLimiter.Decision(false,21));
        for(var request:List.of(new MockHttpServletRequest("POST","/api/institution/templates/preview"),new MockHttpServletRequest("GET","/api/institution/templates/"+UUID.randomUUID()+"/preview"))){
            var response=new MockHttpServletResponse();var chain=new MockFilterChain();filter.doFilter(request,response,chain);
            assertEquals(429,response.getStatus());assertEquals("21",response.getHeader("Retry-After"));assertNull(chain.getRequest());
        }
        verify(limiter,times(2)).take(eq("template-preview:user"),anyString(),eq(15),eq(60));
    }
}
