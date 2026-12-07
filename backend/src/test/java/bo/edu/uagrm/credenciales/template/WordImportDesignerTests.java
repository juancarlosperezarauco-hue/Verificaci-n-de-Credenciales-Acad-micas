package bo.edu.uagrm.credenciales.template;

import static org.junit.jupiter.api.Assertions.*;

import org.apache.poi.xwpf.usermodel.*;
import org.junit.jupiter.api.Test;

import java.io.*;
import java.nio.file.*;
import java.util.*;

class WordImportDesignerTests {
    @Test
    void importsAnOrdinaryWordAndRetainsOriginalFormatAndInstitutionalAssets() throws Exception {
        var source = WordImportFixtures.rawWord();
        var unchanged = source.clone();
        assertThrows(IllegalArgumentException.class, () -> WordCertificateModel.validate(source));
        var inspected = WordImportDesigner.inspect(source, "original.docx");
        assertEquals("LANDSCAPE", inspected.orientation());
        assertTrue(
                inspected.paragraphs().stream()
                        .anyMatch(p -> p.index() == 3 && p.text().contains("María")));
        var adapted =
                WordImportDesigner.adapt(
                        source, WordImportFixtures.selection(), WordImportFixtures.plan(), true);
        WordCertificateModel.validate(adapted);
        try (var before = new XWPFDocument(new ByteArrayInputStream(source));
                var after = new XWPFDocument(new ByteArrayInputStream(adapted))) {
            assertEquals(
                    before.getDocument().getBody().getSectPr().getPgSz().xmlText(),
                    after.getDocument().getBody().getSectPr().getPgSz().xmlText());
            assertEquals(
                    before.getParagraphs().get(1).getCTP().getPPr().xmlText(),
                    after.getParagraphs().get(1).getCTP().getPPr().xmlText());
            assertEquals(
                    before.getParagraphs().get(1).getRuns().getFirst().getCTR().getRPr().xmlText(),
                    after.getParagraphs().get(1).getRuns().getFirst().getCTR().getRPr().xmlText());
            assertEquals("{{studentName}}", after.getParagraphs().get(3).getText());
            assertEquals("{{institutionName}}", after.getParagraphs().get(0).getText());
            assertTrue(after.getParagraphs().get(4).getText().contains("{{programName}}"));
            assertEquals(
                    before.getTables().getFirst().getText(),
                    after.getTables().getFirst().getText());
            assertEquals(
                    before.getHeaderList().getFirst().getText(),
                    after.getHeaderList().getFirst().getText());
            assertArrayEquals(
                    before.getHeaderList().getFirst().getAllPictures().getFirst().getData(),
                    after.getHeaderList().getFirst().getAllPictures().getFirst().getData());
            assertTrue(after.getFooterList().getFirst().getText().contains("{{qrCode}}"));
        }
        assertArrayEquals(unchanged, source);
        var folder = Path.of("target/word-import-sample");
        Files.createDirectories(folder);
        Files.write(folder.resolve("original.docx"), source);
        Files.write(folder.resolve("adapted.docx"), adapted);
    }

    @Test
    void appliesRequestedOrientationOnlyWhenPreservationIsDisabled() throws Exception {
        var adapted =
                WordImportDesigner.adapt(
                        WordImportFixtures.rawWord(),
                        WordImportFixtures.selection(),
                        WordImportFixtures.plan(),
                        false);
        try (var doc = new XWPFDocument(new ByteArrayInputStream(adapted))) {
            assertEquals(
                    "portrait",
                    doc.getDocument().getBody().getSectPr().getPgSz().getOrient().toString());
            assertEquals(
                    "Liberation Sans",
                    doc.getParagraphs().get(1).getRuns().getFirst().getFontFamily());
        }
    }

    @Test
    void sendsOnlyFormatByDefaultAndRedactsTheExplicitlySelectedContext() throws Exception {
        var source = WordImportFixtures.rawWord();
        var noText = WordImportDesigner.context(source, WordImportFixtures.selection(), false);
        assertEquals(Set.of("orientation", "font"), noText.keySet());
        var context =
                WordImportDesigner.context(source, WordImportFixtures.selection(), true).toString();
        assertFalse(context.contains("María Pérez de Ejemplo"));
        assertFalse(context.contains("muestra@ejemplo.test"));
        assertFalse(context.contains("123456789"));
        assertTrue(context.contains("taller"));
    }

    @Test
    void requiresDifferentEditableParagraphsAndKeepsVerificationSafetyRules() throws Exception {
        var source = WordImportFixtures.rawWord();
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        WordImportDesigner.check(
                                source, new WordImportDesigner.Selection(1, 1, 3, null, null)));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        WordImportDesigner.check(
                                source, new WordImportDesigner.Selection(1, 4, 999, null, null)));
        assertThrows(
                IllegalArgumentException.class,
                () -> WordImportDesigner.inspect("not a Word".getBytes(), "bad.docx"));
        var broken = WordImportFixtures.plan();
        var bad =
                new CertificateAssistantClient.Plan(
                        broken.name(),
                        broken.heading(),
                        "Texto {{password}} en {{programName}}",
                        broken.orientation(),
                        broken.font());
        assertThrows(
                IllegalArgumentException.class,
                () -> WordImportDesigner.adapt(source, WordImportFixtures.selection(), bad, true));
    }
}
