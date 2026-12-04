package bo.edu.uagrm.credenciales.template;

import static org.junit.jupiter.api.Assertions.*;

import bo.edu.uagrm.credenciales.credential.PdfSafety;

import com.lowagie.text.*;
import com.lowagie.text.pdf.*;

import org.junit.jupiter.api.Test;

import java.io.*;

class WordPdfConverterTests {
    byte[] pdf(boolean script) {
        var out = new ByteArrayOutputStream();
        var doc = new Document();
        var writer = PdfWriter.getInstance(doc, out);
        doc.open();
        doc.add(new Paragraph("Ensayo"));
        if (script) writer.setOpenAction(PdfAction.javaScript("app.alert('unsafe')", writer));
        doc.close();
        return out.toByteArray();
    }

    @Test
    void neverRemovesExecutableOpenActions() throws Exception {
        byte[] source = pdf(true), output = WordPdfConverter.withoutInitialPageDestination(source);
        assertArrayEquals(source, output);
        assertThrows(IllegalArgumentException.class, () -> new PdfSafety().validate(output));
    }

    @Test
    void removesOnlyAnInitialPageDestinationAndPreservesStaticContent() throws Exception {
        byte[] source;
        try (var reader = new PdfReader(pdf(false));
                var out = new ByteArrayOutputStream()) {
            var stamp = new PdfStamper(reader, out);
            var dest = new PdfArray();
            dest.add(reader.getPageOrigRef(1));
            dest.add(PdfName.FIT);
            reader.getCatalog().put(PdfName.OPENACTION, dest);
            stamp.close();
            source = out.toByteArray();
        }
        byte[] output = WordPdfConverter.withoutInitialPageDestination(source);
        assertDoesNotThrow(() -> new PdfSafety().validate(output));
        try (var reader = new PdfReader(output)) {
            assertNull(reader.getCatalog().get(PdfName.OPENACTION));
            assertEquals(1, reader.getNumberOfPages());
        }
    }
}
