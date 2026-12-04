package bo.edu.uagrm.credenciales.template;

import static org.junit.jupiter.api.Assertions.*;

import bo.edu.uagrm.credenciales.credential.PdfSafety;

import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;

import javax.imageio.ImageIO;

@EnabledIfEnvironmentVariable(named = "DOCUMENT_CONVERTER_TEST_URL", matches = ".+")
class WordConversionIntegrationTests {
    @Test
    void convertsARealPersonalizedWordToOnePageStaticPdf() throws Exception {
        var qr = new ByteArrayOutputStream();
        var matrix =
                new com.google.zxing.qrcode.QRCodeWriter()
                        .encode(
                                "https://example.invalid/verify/CRED-ENSAYO-123",
                                com.google.zxing.BarcodeFormat.QR_CODE,
                                240,
                                240);
        var image = new BufferedImage(240, 240, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < 240; x++)
            for (int y = 0; y < 240; y++)
                image.setRGB(x, y, matrix.get(x, y) ? 0xff000000 : 0xffffffff);
        ImageIO.write(image, "png", qr);
        byte[] model = WordCertificateModel.example();
        byte[] docx =
                WordCertificateModel.personalize(
                        model,
                        Map.of(
                                "studentName",
                                "María Pérez Álvarez",
                                "institutionName",
                                "Institución de ensayo",
                                "programName",
                                "Taller de programación",
                                "documentTitle",
                                "Participación destacada",
                                "documentType",
                                "Reconocimiento",
                                "issueDate",
                                "04/12/2026",
                                "verificationCode",
                                "CRED-ENSAYO-123",
                                "additionalFields",
                                "Duración: 40 horas\nModalidad: Presencial"),
                        qr.toByteArray());
        byte[] pdf =
                new WordPdfConverter(System.getenv("DOCUMENT_CONVERTER_TEST_URL"), new PdfSafety())
                        .convert(docx);
        try (var reader = new PdfReader(pdf)) {
            assertEquals(1, reader.getNumberOfPages());
            String text = new PdfTextExtractor(reader).getTextFromPage(1);
            assertTrue(text.contains("María Pérez Álvarez"));
            assertTrue(text.contains("40 horas"));
            assertTrue(text.contains("Reconocimiento"));
            assertTrue(text.contains("Participación destacada"));
            assertTrue(text.contains("Taller de programación"));
            assertTrue(text.contains("CRED-ENSAYO-123"));
            assertFalse(text.contains("{{"));
        }
        Path folder = Path.of("target/word-sample");
        Files.createDirectories(folder);
        Files.write(folder.resolve("modelo.docx"), model);
        Files.write(folder.resolve("personalizado.docx"), docx);
        Files.write(folder.resolve("certificado.pdf"), pdf);
    }
}
