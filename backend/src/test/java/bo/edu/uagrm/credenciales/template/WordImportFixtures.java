package bo.edu.uagrm.credenciales.template;

import org.apache.poi.wp.usermodel.HeaderFooterType;
import org.apache.poi.xwpf.usermodel.*;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STPageOrientation;

import java.awt.image.BufferedImage;
import java.io.*;
import java.math.BigInteger;

import javax.imageio.ImageIO;

public final class WordImportFixtures {
    private WordImportFixtures() {}

    public static byte[] rawWord() throws Exception {
        try (var doc = new XWPFDocument();
                var out = new ByteArrayOutputStream()) {
            var section = doc.getDocument().getBody().addNewSectPr();
            var size = section.addNewPgSz();
            size.setW(BigInteger.valueOf(16838));
            size.setH(BigInteger.valueOf(11906));
            size.setOrient(STPageOrientation.LANDSCAPE);
            var margin = section.addNewPgMar();
            margin.setTop(BigInteger.valueOf(600));
            margin.setBottom(BigInteger.valueOf(600));
            margin.setLeft(BigInteger.valueOf(1080));
            margin.setRight(BigInteger.valueOf(1080));
            String[] texts = {
                "Institución de referencia (DEMO)",
                "CERTIFICADO",
                "Se otorga a",
                "María Pérez de Ejemplo",
                "Por participar en el taller. María Pérez de Ejemplo, muestra@ejemplo.test,"
                    + " documento 123456789. Documento ficticio sin validez académica.",
                "Firma de demostración"
            };
            for (int i = 0; i < texts.length; i++) {
                var p = doc.createParagraph();
                p.setAlignment(ParagraphAlignment.CENTER);
                p.setSpacingAfter(120);
                var r = p.createRun();
                r.setFontFamily("Liberation Serif");
                r.setFontSize(i == 1 ? 22 : i == 3 ? 20 : 12);
                r.setBold(i == 1 || i == 3);
                r.setColor(i == 1 ? "A33A2F" : "26344A");
                r.setText(texts[i]);
            }
            var table = doc.createTable(1, 2);
            table.getRow(0).getCell(0).setText("Sede de ejemplo");
            table.getRow(0).getCell(1).setText("Gestión 2026");
            var header = doc.createHeader(HeaderFooterType.DEFAULT);
            var p = header.createParagraph();
            p.setAlignment(ParagraphAlignment.CENTER);
            var image = new BufferedImage(30, 10, BufferedImage.TYPE_INT_RGB);
            var g = image.createGraphics();
            g.setColor(java.awt.Color.BLUE);
            g.fillRect(0, 0, 30, 10);
            g.dispose();
            var png = new ByteArrayOutputStream();
            ImageIO.write(image, "PNG", png);
            p.createRun()
                    .addPicture(
                            new ByteArrayInputStream(png.toByteArray()),
                            Document.PICTURE_TYPE_PNG,
                            "logo-original",
                            381000,
                            127000);
            header.createParagraph().createRun().setText("ORIGINAL — conservar este encabezado");
            doc.write(out);
            return out.toByteArray();
        }
    }

    public static WordImportDesigner.Selection selection() {
        return new WordImportDesigner.Selection(1, 4, 3, 0, null);
    }

    public static CertificateAssistantClient.Plan plan() {
        return new CertificateAssistantClient.Plan(
                "Modelo adaptado DEMO",
                "Certificado de participación",
                "Por su participación en {{programName}}. Documento de demostración sin validez"
                    + " académica.",
                "PORTRAIT",
                "SANS");
    }
}
