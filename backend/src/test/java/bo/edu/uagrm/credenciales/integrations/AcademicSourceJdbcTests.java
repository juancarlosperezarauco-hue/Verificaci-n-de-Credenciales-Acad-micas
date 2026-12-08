package bo.edu.uagrm.credenciales.integrations;

import static org.junit.jupiter.api.Assertions.*;

import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;

import java.sql.*;
import java.util.UUID;

class AcademicSourceJdbcTests {
    @Test
    void preparedLookupCannotInjectSqlAndDatabaseUserCannotWrite() throws Exception {
        String url = "jdbc:h2:mem:source-" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1";
        var admin = new JdbcDataSource();
        admin.setURL(url);
        admin.setUser("sa");
        try (var connection = admin.getConnection();
                var statement = connection.createStatement()) {
            statement.execute(
                    "create table source_rows(country varchar,document_type varchar,document_number"
                        + " varchar,academic_code varchar,program_name varchar,academic_state"
                        + " varchar,enrolled_on date,completed_on date)");
            statement.execute(
                    "insert into source_rows values ('BO','CI','DEMO-123','AC-1','Taller"
                        + " DEMO','COMPLETED',DATE '2026-01-01',DATE '2026-02-01')");
            statement.execute("create view trazabilidad_academica_v as select * from source_rows");
            statement.execute("create user trazabilidad_ro password 'readonly-test'");
            statement.execute("grant select on trazabilidad_academica_v to trazabilidad_ro");
        }
        var restricted = new JdbcDataSource();
        restricted.setURL(url.replace(";DB_CLOSE_DELAY=-1", ""));
        restricted.setUser("trazabilidad_ro");
        restricted.setPassword("readonly-test");
        var source = new AcademicSourceJdbc(restricted, "trazabilidad_academica_v");
        assertEquals("Taller DEMO", source.lookup("BO", "CI", "DEMO-123").getFirst().programName());
        assertTrue(source.lookup("BO", "CI", "' OR 1=1 --").isEmpty());
        assertTrue(source.lookup("PE", "CI", "DEMO-123").isEmpty());
        assertThrows(
                IllegalArgumentException.class,
                () -> new AcademicSourceJdbc(restricted, "source_rows; delete from source_rows"));
        try (var connection = restricted.getConnection();
                var statement = connection.createStatement()) {
            assertThrows(
                    SQLException.class, () -> statement.executeUpdate("delete from source_rows"));
            assertThrows(
                    SQLException.class,
                    () ->
                            statement.executeUpdate(
                                    "insert into source_rows (country) values ('XX')"));
        }
    }
}
