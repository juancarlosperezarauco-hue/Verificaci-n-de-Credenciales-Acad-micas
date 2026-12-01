package bo.edu.uagrm.credenciales.security;

import javax.sql.DataSource;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.annotation.*;

/** Runtime connections must never use a PostgreSQL administration role in production. */
@Configuration
@Profile({"production", "database-least-privilege"})
public class ProductionDatabaseRole {
    @Bean static BeanPostProcessor checkRuntimeDatabaseRole(){
        return new BeanPostProcessor(){
            @Override public Object postProcessAfterInitialization(Object bean,String name){
                if(name.equals("dataSource")&&bean instanceof DataSource source)verify(source);
                return bean;
            }
        };
    }
    static void verify(DataSource source){
        try(var connection=source.getConnection();var statement=connection.prepareStatement(
                "select rolsuper or rolreplication or rolbypassrls or exists(select 1 from pg_auth_members where member=pg_roles.oid),"
                + "rolcreaterole,rolcreatedb,"
                + "has_schema_privilege(current_user,current_schema(),'CREATE') or has_database_privilege(current_user,current_database(),'CREATE') "
                + "or has_database_privilege(current_user,current_database(),'TEMPORARY'),"
                + "exists(select 1 from pg_tables where schemaname=current_schema() and tableowner=current_user) "
                + "from pg_roles where rolname=current_user")){
            statement.setQueryTimeout(3);
            try(var result=statement.executeQuery()){
                if(!result.next()||result.getBoolean(1)||result.getBoolean(2)||result.getBoolean(3)||result.getBoolean(4)||result.getBoolean(5))
                    throw new BeanCreationException("La conexión de aplicación requiere un rol PostgreSQL sin privilegios administrativos. Usa credenciales separadas para Flyway.");
            }
        }catch(java.sql.SQLException failure){
            throw new BeanCreationException("No se pudo validar el mínimo privilegio de la conexión PostgreSQL.");
        }
    }
}
