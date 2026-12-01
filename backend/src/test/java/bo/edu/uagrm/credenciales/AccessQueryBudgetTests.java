package bo.edu.uagrm.credenciales;

import bo.edu.uagrm.credenciales.platform.PlatformService;
import bo.edu.uagrm.credenciales.rbac.*;
import bo.edu.uagrm.credenciales.storage.DocumentStoragePort;
import bo.edu.uagrm.credenciales.tenant.*;
import bo.edu.uagrm.credenciales.user.AppUser;
import bo.edu.uagrm.credenciales.user.AppUserRepository;
import jakarta.persistence.EntityManagerFactory;
import java.nio.file.*;
import java.util.*;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** Fictitious data only. Compare query growth under identical fixture sizes. */
@SpringBootTest(properties="spring.jpa.properties.hibernate.generate_statistics=true")
@ActiveProfiles("test")
class AccessQueryBudgetTests {
    @Autowired TenantRepository tenants;
    @Autowired AppUserRepository users;
    @Autowired RoleRepository roles;
    @Autowired RolePermissionRepository grants;
    @Autowired UserRoleRepository assignments;
    @Autowired AccessManagementService management;
    @Autowired AccessService access;
    @Autowired PlatformService platform;
    @Autowired EntityManagerFactory factory;
    @MockitoBean DocumentStoragePort storage;

    @Test void measureAccessAndPlatformQueries() throws Exception {
        var institution=tenants.save(new Tenant("QUERY BUDGET FIXTURE", "queries-"+UUID.randomUUID(),InstitutionType.UNIVERSIDAD));
        var worker=new AppUser(institution,"query@example.test","not-a-login-hash",bo.edu.uagrm.credenciales.user.UserRole.CUSTOM);
        users.save(worker);
        for(int i=0;i<8;i++) {
            var role=roles.save(new Role(institution.getId(),"Role "+i));
            grants.save(new RolePermission(role.getId(),"STUDENT_VIEW"));
            assignments.save(new UserRole(institution.getId(),worker.getId(),role.getId()));
            var other=users.save(new AppUser(institution,"query-"+i+"@example.test","not-a-login-hash",bo.edu.uagrm.credenciales.user.UserRole.CUSTOM));
            assignments.save(new UserRole(institution.getId(),other.getId(),role.getId()));
        }
        var statistics=factory.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();management.users(institution.getId());long userQueries=statistics.getPrepareStatementCount();
        statistics.clear();management.roles(institution.getId());long roleQueries=statistics.getPrepareStatementCount();
        statistics.clear();access.principal(worker);long permissionQueries=statistics.getPrepareStatementCount();
        for(int i=0;i<7;i++)tenants.save(new Tenant("QUERY PLATFORM "+i,"queries-"+UUID.randomUUID(),InstitutionType.COLEGIO));
        statistics.clear();int count=platform.list().size();long platformQueries=statistics.getPrepareStatementCount();
        String json="{\"users\":9,\"roles\":8,\"userListQueries\":"+userQueries+",\"roleListQueries\":"+roleQueries
                +",\"effectivePermissionQueries\":"+permissionQueries+",\"platformTenants\":"+count+",\"platformListQueries\":"+platformQueries+"}";
        System.out.println("QUERY_BUDGET "+json);
        var output=System.getProperty("audit.query-output");
        if(output!=null)Files.writeString(Path.of(output),json);
        if(!Boolean.getBoolean("audit.baseline-only")) {
            org.junit.jupiter.api.Assertions.assertTrue(userQueries<=2,"User list must use at most two queries");
            org.junit.jupiter.api.Assertions.assertTrue(roleQueries<=2,"Role list must use at most two queries");
            org.junit.jupiter.api.Assertions.assertTrue(permissionQueries<=2,"Permissions must be loaded in a tenant-scoped batch");
            org.junit.jupiter.api.Assertions.assertTrue(platformQueries<=3,"Platform query count must not grow with tenants");
        }
    }
}
