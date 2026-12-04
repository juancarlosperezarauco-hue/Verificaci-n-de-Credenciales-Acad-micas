package bo.edu.uagrm.credenciales.template;

import static org.junit.jupiter.api.Assertions.*;

import bo.edu.uagrm.credenciales.tenant.*;

import org.apache.poi.xwpf.usermodel.*;
import org.junit.jupiter.api.Test;

import java.io.*;

class InstitutionalWordDesignerTests {
    @Test
    void adaptsTheSameWordAgainWithoutRemovingVerificationOrOtherParagraphs() throws Exception {
        var tenant = new Tenant("Institución ficticia", "ensayo", InstitutionType.INSTITUTO);
        var first =
                new CertificateAssistantClient.Plan(
                        "Modelo",
                        "Certificado de participación",
                        "Por su participación en {{programName}}.",
                        "LANDSCAPE",
                        "SERIF");
        var original = WordCertificateModel.example();
        var unchanged = original.clone();
        byte[] one = InstitutionalWordDesigner.design(original, first, tenant, null);
        var second =
                new CertificateAssistantClient.Plan(
                        "Revisión",
                        "Reconocimiento académico",
                        "Por completar {{programName}}, correspondiente a {{documentTitle}}.",
                        "PORTRAIT",
                        "SANS");
        byte[] two = InstitutionalWordDesigner.design(one, second, tenant, null);
        WordCertificateModel.validate(two);
        try (var doc = new XWPFDocument(new ByteArrayInputStream(two))) {
            String text =
                    doc.getParagraphs().stream()
                            .map(XWPFParagraph::getText)
                            .collect(java.util.stream.Collectors.joining("\n"));
            assertTrue(text.contains("Reconocimiento académico"));
            assertFalse(text.contains("Certificado de participación"));
            assertTrue(text.contains("{{studentName}}"));
            assertTrue(text.contains("{{qrCode}}"));
            assertTrue(text.contains("{{verificationCode}}"));
            assertTrue(text.contains("{{institutionName}}"));
            assertEquals(
                    "portrait",
                    doc.getDocument().getBody().getSectPr().getPgSz().getOrient().toString());
        }
        assertArrayEquals(unchanged, original, "The source is not changed");
    }

    @Test
    void rejectsAnUnrecognizableModelInsteadOfSilentlyReplacingItsDesign() throws Exception {
        byte[] source;
        try (var doc = new XWPFDocument();
                var out = new ByteArrayOutputStream()) {
            for (var text : new String[] {"{{studentName}}", "{{verificationCode}}", "{{qrCode}}"})
                doc.createParagraph().createRun().setText(text);
            doc.write(out);
            source = out.toByteArray();
        }
        WordCertificateModel.validate(source);
        assertThrows(
                IllegalArgumentException.class,
                () -> InstitutionalWordDesigner.requireEditable(source));
    }
}
