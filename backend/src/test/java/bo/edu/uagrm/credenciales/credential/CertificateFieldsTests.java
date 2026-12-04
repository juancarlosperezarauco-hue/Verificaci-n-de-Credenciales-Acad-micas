package bo.edu.uagrm.credenciales.credential;

import static org.junit.jupiter.api.Assertions.*;

import bo.edu.uagrm.credenciales.credential.CertificateFields.Field;

import org.junit.jupiter.api.Test;

import java.util.*;

class CertificateFieldsTests {
    @Test
    void allFieldsAreOptionalAndBlankValuesAreOmitted() {
        assertEquals(List.of(), CertificateFields.normalize(null));
        assertEquals(List.of(), CertificateFields.normalize(List.of(new Field("", "  "))));
    }

    @Test
    void individualValuesOverrideCommonLabelsWithoutTouchingUnrelatedFields() {
        var fields =
                CertificateFields.merge(
                        List.of(new Field("Duración", "40 horas"), new Field("Sede", "Central")),
                        List.of(new Field("duración", "80 horas")));
        assertEquals(2, fields.size());
        assertTrue(fields.stream().anyMatch(f -> f.value().equals("80 horas")));
        assertFalse(fields.stream().anyMatch(f -> f.value().equals("40 horas")));
        assertEquals(fields, CertificateFields.decode(CertificateFields.encode(fields)));
    }

    @Test
    void rejectsDuplicatesControlsMissingLabelsAndExcessiveData() {
        for (var fields :
                List.of(
                        List.of(new Field("Sede", "A"), new Field("sede", "B")),
                        List.of(new Field("", "A")),
                        List.of(new Field("Dato\nincorrecto", "A")),
                        Collections.nCopies(9, new Field("Dato", "A"))))
            assertThrows(IllegalArgumentException.class, () -> CertificateFields.normalize(fields));
    }
}
