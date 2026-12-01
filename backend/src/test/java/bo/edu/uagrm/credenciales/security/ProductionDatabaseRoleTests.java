package bo.edu.uagrm.credenciales.security;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import java.sql.*;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.BeanCreationException;

class ProductionDatabaseRoleTests {
    @Test void rejectsEveryAdministrativeCapabilityWithoutDisclosingConnectionData()throws Exception{
        for(int privilege=1;privilege<=5;privilege++){
            DataSource source=mock(DataSource.class);Connection connection=mock(Connection.class);
            PreparedStatement statement=mock(PreparedStatement.class);ResultSet result=mock(ResultSet.class);
            when(source.getConnection()).thenReturn(connection);when(connection.prepareStatement(anyString())).thenReturn(statement);
            when(statement.executeQuery()).thenReturn(result);when(result.next()).thenReturn(true);when(result.getBoolean(privilege)).thenReturn(true);
            assertThrows(BeanCreationException.class,()->ProductionDatabaseRole.verify(source));verify(connection).close();
        }
    }
    @Test void acceptsAnUnprivilegedRoleAndSanitizesDatabaseFailures()throws Exception{
        DataSource source=mock(DataSource.class);Connection connection=mock(Connection.class);
        PreparedStatement statement=mock(PreparedStatement.class);ResultSet result=mock(ResultSet.class);
        when(source.getConnection()).thenReturn(connection);when(connection.prepareStatement(anyString())).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(result);when(result.next()).thenReturn(true);
        assertDoesNotThrow(()->ProductionDatabaseRole.verify(source));
        when(source.getConnection()).thenThrow(new SQLException("SENSITIVE-CONNECTION-DETAIL"));
        assertFalse(assertThrows(BeanCreationException.class,()->ProductionDatabaseRole.verify(source)).getMessage().contains("SENSITIVE"));
    }
}
