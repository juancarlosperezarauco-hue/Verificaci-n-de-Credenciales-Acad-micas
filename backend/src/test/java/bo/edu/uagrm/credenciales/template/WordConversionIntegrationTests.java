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
    void ordinaryWordImportPreservesTheLayoutAndFitsWithRealVerificationFooter() throws Exception {
        var source = WordImportFixtures.rawWord();
        var converter =
                new WordPdfConverter(System.getenv("DOCUMENT_CONVERTER_TEST_URL"), new PdfSafety());
        var folder = Path.of("target/word-sample");
        Files.createDirectories(folder);
        Files.write(folder.resolve("import-original.pdf"), converter.convert(source));
        var qr = new ByteArrayOutputStream();
        var matrix =
                new com.google.zxing.qrcode.QRCodeWriter()
                        .encode(
                                "https://example.invalid/verify/MUESTRA-IMPORTADA",
                                com.google.zxing.BarcodeFormat.QR_CODE,
                                240,
                                240);
        var image = new BufferedImage(240, 240, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < 240; x++)
            for (int y = 0; y < 240; y++)
                image.setRGB(x, y, matrix.get(x, y) ? 0xff000000 : 0xffffffff);
        ImageIO.write(image, "png", qr);
        image.flush();
        for (boolean preserve : List.of(true, false)) {
            var adapted =
                    WordImportDesigner.adapt(
                            source,
                            WordImportFixtures.selection(),
                            WordImportFixtures.plan(),
                            preserve);
            var word =
                    WordCertificateModel.personalize(
                            adapted,
                            Map.of(
                                    "studentName",
                                    "Estudiante de muestra",
                                    "institutionName",
                                    "Institución ficticia DEMO",
                                    "programName",
                                    "Taller de programación DEMO",
                                    "issueDate",
                                    "07/12/2026",
                                    "verificationCode",
                                    "MUESTRA-IMPORTADA",
                                    "additionalFields",
                                    "Duración: 12 horas (ejemplo)"),
                            qr.toByteArray());
            var pdf = converter.convert(word);
            try (var reader = new PdfReader(pdf)) {
                assertEquals(1, reader.getNumberOfPages());
                var size = reader.getPageSize(1);
                assertEquals(preserve, size.getWidth() > size.getHeight());
                var text = new PdfTextExtractor(reader).getTextFromPage(1);
                for (String expected :
                        List.of(
                                "Estudiante de muestra",
                                "Taller de programación DEMO",
                                "MUESTRA-IMPORTADA",
                                "ORIGINAL",
                                "Sede")) assertTrue(text.contains(expected), expected);
                assertFalse(text.contains("{{"));
                assertFalse(text.contains("María Pérez de Ejemplo"));
                assertFalse(text.contains("muestra@ejemplo.test"));
            }
            Files.write(folder.resolve("import-adapted-" + preserve + ".pdf"), pdf);
        }
    }

    @Test
    void assistedInstitutionalModelsRemainOnePageWithLogoAndSignatory() throws Exception {
        var tenant =
                new bo.edu.uagrm.credenciales.tenant.Tenant(
                        "Institución de ensayo",
                        "ensayo",
                        bo.edu.uagrm.credenciales.tenant.InstitutionType.INSTITUTO);
        tenant.updateBranding(
                "#22D3EE",
                "#2563EB",
                "#A855F7",
                bo.edu.uagrm.credenciales.tenant.BrandingStyle.MODERNO,
                "Representante de ensayo",
                "Dirección académica");
        tenant.attachLogo("fixture", "logo.png", "image/png");
        var image = new BufferedImage(120, 60, BufferedImage.TYPE_INT_RGB);
        var logo = new ByteArrayOutputStream();
        ImageIO.write(image, "png", logo);
        image.flush();
        var values =
                Map.of(
                        "studentName",
                        "María Pérez de ensayo",
                        "institutionName",
                        tenant.getName(),
                        "programName",
                        "Taller de programación",
                        "documentTitle",
                        "Participación destacada",
                        "documentType",
                        "Certificado",
                        "issueDate",
                        "04/12/2026",
                        "verificationCode",
                        "MUESTRA-ENSAYO",
                        "additionalFields",
                        "");
        for (String orientation : List.of("LANDSCAPE", "PORTRAIT")) {
            var plan =
                    new CertificateAssistantClient.Plan(
                            "Modelo de ensayo",
                            "Certificado de participación",
                            "Por su participación en {{programName}}, correspondiente a"
                                + " {{documentTitle}}.",
                            orientation,
                            "SERIF");
            var model = InstitutionalWordDesigner.design(null, plan, tenant, logo.toByteArray());
            var personalized = WordCertificateModel.personalize(model, values, logo.toByteArray());
            var converted =
                    new WordPdfConverter(
                                    System.getenv("DOCUMENT_CONVERTER_TEST_URL"), new PdfSafety())
                            .convert(personalized);
            try (var reader = new PdfReader(converted)) {
                assertEquals(1, reader.getNumberOfPages());
                String text = new PdfTextExtractor(reader).getTextFromPage(1);
                assertTrue(text.contains(tenant.getName()));
                assertTrue(text.contains("Representante de ensayo"));
            }
            var folder = Path.of("target/word-sample");
            Files.createDirectories(folder);
            Files.write(folder.resolve("asistido-" + orientation + ".pdf"), converted);
        }
    }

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
