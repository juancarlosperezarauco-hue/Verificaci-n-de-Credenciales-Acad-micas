package bo.edu.uagrm.credenciales.integrations;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import bo.edu.uagrm.credenciales.identity.StudentAccount;
import bo.edu.uagrm.credenciales.identityreview.*;
import bo.edu.uagrm.credenciales.shared.TenantAccess;

import org.junit.jupiter.api.Test;

import java.util.*;

class AcademicSourceAccessTests {
    @Test
    void cachedAndDirectQueriesRequireCurrentIdentityVerifiedByTheSameTenant() {
        UUID tenant = UUID.randomUUID(), student = UUID.randomUUID();
        var access = mock(TenantAccess.class);
        var identities = mock(IdentityReviewService.class);
        var account = mock(StudentAccount.class);
        when(access.linked(student, tenant, true)).thenReturn(account);
        when(account.isEmailVerified()).thenReturn(true);
        when(account.isProfileComplete()).thenReturn(true);
        var policy = new AcademicSourceAccess(access, identities);
        var review = mock(IdentityReviewDtos.Item.class);
        when(review.tenantId()).thenReturn(tenant);
        when(review.sharingActive()).thenReturn(true);
        when(review.effectiveStatus()).thenReturn("VERIFIED");
        when(identities.own(student))
                .thenReturn(new IdentityReviewDtos.Own(true, true, List.of(), List.of(review)));
        assertSame(account, policy.authorize(tenant, student));
        when(review.profileChanged()).thenReturn(true);
        assertThrows(
                org.springframework.web.server.ResponseStatusException.class,
                () -> policy.authorize(tenant, student));
        when(review.profileChanged()).thenReturn(false);
        when(review.tenantId()).thenReturn(UUID.randomUUID());
        assertThrows(
                org.springframework.web.server.ResponseStatusException.class,
                () -> policy.authorize(tenant, student));
        when(review.tenantId()).thenReturn(tenant);
        when(review.sharingActive()).thenReturn(false);
        assertThrows(
                org.springframework.web.server.ResponseStatusException.class,
                () -> policy.authorize(tenant, student));
        when(review.sharingActive()).thenReturn(true);
        when(review.effectiveStatus()).thenReturn("PENDING");
        assertThrows(
                org.springframework.web.server.ResponseStatusException.class,
                () -> policy.authorize(tenant, student));
        when(account.isEmailVerified()).thenReturn(false);
        assertThrows(
                org.springframework.web.server.ResponseStatusException.class,
                () -> policy.authorize(tenant, student));
    }
}
