package bo.edu.uagrm.credenciales.integrations;

import java.sql.*;
import java.time.*;
import java.util.*;

import javax.sql.DataSource;

/**
 * Fixed projection from an institutional read-only view. No SQL, table or CI comes from the API.
 */
public final class AcademicSourceJdbc {
    private final DataSource source;
    private final String sql;

    public record Row(
            String academicCode,
            String programName,
            String academicState,
            LocalDate enrolledOn,
            LocalDate completedOn) {}

    public AcademicSourceJdbc(DataSource source, String view) {
        if (!view.matches("[a-z][a-z0-9_]{0,62}(\\.[a-z][a-z0-9_]{0,62})?"))
            throw new IllegalArgumentException("Vista institucional inválida.");
        this.source = source;
        sql =
                "SELECT academic_code,program_name,academic_state,enrolled_on,completed_on FROM "
                        + view
                        + " WHERE country=? AND document_type=? AND document_number=? ORDER BY"
                        + " academic_code";
    }

    public List<Row> lookup(String country, String documentType, String documentNumber) {
        try (var connection = source.getConnection()) {
            // JDBC readOnly is only a hint in Informix. Real GRANT SELECT must be enforced by its
            // DBA.
            connection.setReadOnly(true);
            try (var statement = connection.prepareStatement(sql)) {
                statement.setQueryTimeout(5);
                statement.setMaxRows(101);
                statement.setString(1, country);
                statement.setString(2, documentType);
                statement.setString(3, documentNumber);
                try (var result = statement.executeQuery()) {
                    List<Row> rows = new ArrayList<>();
                    while (result.next()) {
                        if (rows.size() == 100) throw IntegrationHttp.unavailable();
                        rows.add(
                                new Row(
                                        text(result, 1, 80),
                                        text(result, 2, 180),
                                        text(result, 3, 30),
                                        date(result, 4),
                                        date(result, 5)));
                    }
                    return List.copyOf(rows);
                }
            }
        } catch (SQLException failure) {
            throw IntegrationHttp.unavailable();
        }
    }

    private static String text(ResultSet rs, int index, int max) throws SQLException {
        String value = rs.getString(index);
        if (value == null || value.length() > max) throw IntegrationHttp.unavailable();
        return value;
    }

    private static LocalDate date(ResultSet rs, int index) throws SQLException {
        var value = rs.getDate(index);
        return value == null ? null : value.toLocalDate();
    }
}
