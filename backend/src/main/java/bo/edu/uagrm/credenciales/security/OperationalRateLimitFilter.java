package bo.edu.uagrm.credenciales.security;

import jakarta.servlet.*;
import jakarta.servlet.http.*;

import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/** Distributed budgets for expensive operations; no per-user/tenant metric labels. */
public final class OperationalRateLimitFilter extends OncePerRequestFilter {
    private final AuthRateLimiter limiter;

    public OperationalRateLimitFilter(AuthRateLimiter limiter) {
        this.limiter = limiter;
    }

    private record Budget(String category, String permission, int perUser, int perTenant) {}

    private Budget budget(String method, String path) {
        if (method.equals("POST")
                && path.matches("/api/credentials/[0-9a-fA-F-]{36}/(archive|academic-check)"))
            return new Budget("credential-evidence", "CREDENTIAL_CREATE", 10, 30);
        if (method.equals("POST") && path.matches("/api/credentials/[0-9a-fA-F-]{36}/anchor"))
            return new Budget("credential-anchor", "CREDENTIAL_ISSUE", 10, 30);
        if (method.equals("GET") && path.matches("/api/credentials/[0-9a-fA-F-]{36}/portable"))
            return new Budget("credential-portable", "CREDENTIAL_VIEW", 15, 45);
        if (method.equals("POST")
                && path.matches("/api/institution/students/[0-9a-fA-F-]{36}/academic-source"))
            return new Budget("academic-source", "STUDENT_VIEW", 10, 30);
        if (method.equals("POST")
                && path.matches("/api/institution/templates/assistant/(word/)?suggest"))
            return new Budget("certificate-assistant", "TEMPLATE_MANAGE", 4, 12);
        if (method.equals("POST")
                && path.matches("/api/institution/templates/assistant/(word/)?(preview|save)"))
            return new Budget("assistant-preview", "TEMPLATE_MANAGE", 10, 30);
        if (method.equals("POST")
                && (path.equals("/api/institution/templates/word")
                        || path.equals("/api/institution/templates/assistant/word/inspect")))
            return new Budget("word-model-upload", "TEMPLATE_MANAGE", 10, 30);
        if (method.equals("POST")
                && path.matches("/api/institution/activities/[0-9a-fA-F-]{36}/preview"))
            return new Budget("activity-preview", "CREDENTIAL_CREATE", 15, 45);
        if (method.equals("POST")
                && path.matches("/api/institution/activities/[0-9a-fA-F-]{36}/drafts"))
            return new Budget("activity-drafts", "CREDENTIAL_CREATE", 10, 30);
        if (method.equals("POST")
                && path.matches("/api/institution/activities/[0-9a-fA-F-]{36}/participants"))
            return new Budget("activity-roster", "CREDENTIAL_CREATE", 10, 30);
        if (method.equals("GET")
                && path.matches("/api/institution/reports/credentials\\.(pdf|xlsx)"))
            return new Budget("report-export", "REPORT_VIEW", 10, 30);
        if (method.equals("POST")
                && path.matches(
                        "/api/institution/identity-verifications/[0-9a-fA-F-]{36}/analysis"))
            return new Budget("identity-analysis", "IDENTITY_REVIEW", 10, 30);
        if (method.equals("POST")
                && path.matches("/api/credentials/[0-9a-fA-F-]{36}/generate-document"))
            return new Budget("pdf-generation", "CREDENTIAL_CREATE", 15, 60);
        if (method.equals("POST") && path.equals("/api/institution/templates/preview"))
            return new Budget("template-preview", "TEMPLATE_MANAGE", 15, 45);
        if (method.equals("GET")
                && path.matches("/api/institution/templates/[0-9a-fA-F-]{36}/preview"))
            return new Budget("template-preview", "TEMPLATE_VIEW", 15, 45);
        if (method.equals("POST") && path.matches("/api/credentials/[0-9a-fA-F-]{36}/sign"))
            return new Budget("pdf-signing", "CREDENTIAL_SIGN", 15, 60);
        return null;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        var selected =
                budget(
                        request.getMethod(),
                        request.getRequestURI().substring(request.getContextPath().length()));
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!limiter.enabled()
                || selected == null
                || authentication == null
                || !(authentication.getPrincipal() instanceof UserPrincipal principal)
                || principal.tenantId() == null
                || !principal.permissions().contains(selected.permission())) {
            chain.doFilter(request, response);
            return;
        }
        var user =
                limiter.take(
                        selected.category() + ":user",
                        principal.userId().toString(),
                        selected.perUser(),
                        60);
        if (!user.allowed()) {
            deny(response, user.retryAfter());
            return;
        }
        var tenant =
                limiter.take(
                        selected.category() + ":tenant",
                        principal.tenantId().toString(),
                        selected.perTenant(),
                        60);
        if (!tenant.allowed()) {
            deny(response, tenant.retryAfter());
            return;
        }
        chain.doFilter(request, response);
    }

    private void deny(HttpServletResponse response, long seconds) throws IOException {
        response.setStatus(429);
        response.setHeader("Retry-After", Long.toString(seconds));
        response.setHeader("Cache-Control", "no-store");
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter()
                .write(
                        "{\"message\":\"La operación alcanzó su límite temporal. Espera antes de"
                                + " volver a intentarlo.\"}");
    }
}
