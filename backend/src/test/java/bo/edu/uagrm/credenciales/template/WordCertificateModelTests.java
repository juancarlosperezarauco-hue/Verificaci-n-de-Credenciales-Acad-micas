package bo.edu.uagrm.credenciales.template;

import static org.junit.jupiter.api.Assertions.*;

import org.apache.poi.xwpf.usermodel.*;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;
import java.util.zip.*;

import javax.imageio.ImageIO;

class WordCertificateModelTests {
    byte[] png() throws Exception {
        var out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(20, 20, BufferedImage.TYPE_INT_RGB), "png", out);
        return out.toByteArray();
    }

    byte[] bytes(XWPFDocument doc) throws Exception {
        var out = new ByteArrayOutputStream();
        doc.write(out);
        return out.toByteArray();
    }

    @Test
    void replacesSplitRunsTablesAndHeadersWithoutLosingStylesOrLeavingMarkers() throws Exception {
        try (var doc = new XWPFDocument()) {
            var p = doc.createParagraph();
            p.createRun().setText("Hola ");
            var bold = p.createRun();
            bold.setBold(true);
            bold.setText("{{student");
            p.createRun().setText("Name}}, gracias.");
            var table = doc.createTable(1, 1);
            table.getRow(0).getCell(0).setText("{{verificationCode}}");
            doc.createParagraph().createRun().setText("{{qrCode}}");
            doc.createParagraph().createRun().setText("{{additionalFields}}");
            var logoImage = new BufferedImage(20, 20, BufferedImage.TYPE_INT_RGB);
            logoImage.setRGB(0, 0, 0xffff0000);
            var logo = new ByteArrayOutputStream();
            ImageIO.write(logoImage, "png", logo);
            doc.createParagraph()
                    .createRun()
                    .addPicture(
                            new ByteArrayInputStream(logo.toByteArray()),
                            org.apache.poi.xwpf.usermodel.Document.PICTURE_TYPE_PNG,
                            "logo.png",
                            org.apache.poi.util.Units.toEMU(20),
                            org.apache.poi.util.Units.toEMU(20));
            var header = doc.createHeader(org.apache.poi.wp.usermodel.HeaderFooterType.DEFAULT);
            header.createParagraph().createRun().setText("{{institutionName}}");
            byte[] result =
                    WordCertificateModel.personalize(
                            bytes(doc),
                            Map.of(
                                    "studentName",
                                    "María Pérez",
                                    "verificationCode",
                                    "CRED-123",
                                    "institutionName",
                                    "UAGRM",
                                    "additionalFields",
                                    "Duración: 40 horas\nModalidad: Presencial"),
                            png());
            try (var rendered = new XWPFDocument(new ByteArrayInputStream(result))) {
                assertEquals(
                        "Hola María Pérez, gracias.", rendered.getParagraphs().get(0).getText());
                assertTrue(rendered.getParagraphs().get(0).getRuns().get(1).isBold());
                assertEquals(
                        "CRED-123", rendered.getTables().get(0).getRow(0).getCell(0).getText());
                assertTrue(rendered.getHeaderList().getFirst().getText().contains("UAGRM"));
                assertEquals(2, rendered.getAllPictures().size());
                assertTrue(
                        rendered.getAllPictures().stream()
                                .anyMatch(picture ->
                                        Arrays.equals(logo.toByteArray(), picture.getData())));
                assertTrue(
                        rendered.getParagraphs()
                                .get(2)
                                .getText()
                                .contains("Modalidad: Presencial"));
            }
        }
    }

    @Test
    void exampleIsValidAndCanBePersonalizedWithoutOptionalData() throws Exception {
        byte[] model = WordCertificateModel.example();
        assertDoesNotThrow(() -> WordCertificateModel.validate(model));
        assertNotNull(
                WordCertificateModel.personalize(
                        model, Map.of("studentName", "Juan", "verificationCode", "TEST"), png()));
    }

    @Test
    void rejectsMissingRequiredMarkersUnknownMarkersAndInvalidZip() throws Exception {
        assertThrows(
                IllegalArgumentException.class, () -> WordCertificateModel.validate(new byte[30]));
        try (var doc = new XWPFDocument()) {
            doc.createParagraph().createRun().setText("{{studentName}} {{unknown}}");
            assertThrows(
                    IllegalArgumentException.class,
                    () -> WordCertificateModel.validate(bytes(doc)));
        }
    }

    @Test
    void rejectsExternalRelationshipsAndEmbeddedMacroParts() throws Exception {
        for (String bad : List.of("word/vbaProject.bin", "word/_rels/external.rels")) {
            var out = new ByteArrayOutputStream();
            try (var output = new ZipOutputStream(out);
                    var input =
                            new ZipInputStream(
                                    new ByteArrayInputStream(WordCertificateModel.example()))) {
                ZipEntry e;
                while ((e = input.getNextEntry()) != null) {
                    output.putNextEntry(new ZipEntry(e.getName()));
                    input.transferTo(output);
                    output.closeEntry();
                }
                output.putNextEntry(new ZipEntry(bad));
                output.write(
                        bad.endsWith(".bin")
                                ? new byte[] {1}
                                : "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"x\" Type=\"x\" Target=\"https://example.test\" TargetMode=\"External\"/></Relationships>"
                                        .getBytes(java.nio.charset.StandardCharsets.UTF_8));
                output.closeEntry();
            }
            assertThrows(
                    IllegalArgumentException.class,
                    () -> WordCertificateModel.validate(out.toByteArray()));
            assertThrows(
                    IllegalArgumentException.class,
                    () -> WordCertificateModel.validateStructure(out.toByteArray()));
        }
    }
}
