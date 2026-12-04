package bo.edu.uagrm.credenciales.credential;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.text.Normalizer;
import java.util.*;

/** Optional institutional data, copied to a document rather than to a global identity. */
public final class CertificateFields {
    public record Field(String label, String value) {}

    private static final ObjectMapper JSON = new ObjectMapper();

    private CertificateFields() {}

    public static List<Field> normalize(List<Field> input) {
        if (input == null) return List.of();
        if (input.size() > 8)
            throw new IllegalArgumentException("Agrega como máximo ocho datos adicionales.");
        var result = new ArrayList<Field>();
        var labels = new HashSet<String>();
        int length = 0;
        for (var field : input) {
            if (field == null) throw new IllegalArgumentException("Revisa los datos adicionales.");
            String label = clean(field.label()), value = clean(field.value());
            if (value.isEmpty()) continue;
            if (label.isEmpty() || label.length() > 50 || value.length() > 200)
                throw new IllegalArgumentException(
                        "Cada dato necesita un nombre de hasta 50 caracteres y un valor de hasta 200.");
            if (label.indexOf('\n') >= 0
                    || label.codePoints().anyMatch(Character::isISOControl)
                    || value.codePoints().anyMatch(c -> Character.isISOControl(c) && c != '\n'))
                throw new IllegalArgumentException(
                        "Los datos adicionales contienen caracteres no admitidos.");
            if (!labels.add(label.toLowerCase(Locale.ROOT)))
                throw new IllegalArgumentException("Hay nombres de datos adicionales repetidos.");
            length += label.length() + value.length();
            result.add(new Field(label, value));
        }
        if (length > 1200)
            throw new IllegalArgumentException(
                    "Reduce el texto de los datos adicionales a 1200 caracteres.");
        return List.copyOf(result);
    }

    public static List<Field> merge(List<Field> common, List<Field> individual) {
        var values = new LinkedHashMap<String, Field>();
        for (var field : normalize(common))
            values.put(field.label().toLowerCase(Locale.ROOT), field);
        for (var field : normalize(individual))
            values.put(field.label().toLowerCase(Locale.ROOT), field);
        return normalize(new ArrayList<>(values.values()));
    }

    public static String encode(List<Field> fields) {
        try {
            return JSON.writeValueAsString(normalize(fields));
        } catch (com.fasterxml.jackson.core.JsonProcessingException error) {
            throw new IllegalStateException("No se pudieron guardar los datos adicionales.");
        }
    }

    public static List<Field> decode(String value) {
        if (value == null || value.isBlank()) return List.of();
        try {
            return normalize(JSON.readValue(value, new TypeReference<List<Field>>() {}));
        } catch (com.fasterxml.jackson.core.JsonProcessingException error) {
            throw new IllegalStateException("No se pudieron leer los datos adicionales.");
        }
    }

    private static String clean(String value) {
        return value == null ? "" : Normalizer.normalize(value.strip(), Normalizer.Form.NFC);
    }
}
