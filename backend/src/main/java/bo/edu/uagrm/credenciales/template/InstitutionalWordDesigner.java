package bo.edu.uagrm.credenciales.template;

import bo.edu.uagrm.credenciales.tenant.Tenant;

import org.apache.poi.util.Units;
import org.apache.poi.xwpf.usermodel.*;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STPageOrientation;

import java.io.*;
import java.math.BigInteger;
import java.util.*;

/** Builds OOXML locally. Provider text never becomes XML, code, URLs or an image. */
public final class InstitutionalWordDesigner {
    private InstitutionalWordDesigner() {}

    public static void requireEditable(byte[] bytes) {
        WordCertificateModel.validate(bytes);
        try (var doc = new XWPFDocument(new ByteArrayInputStream(bytes))) {
            zones(doc);
        } catch (IOException invalid) {
            throw new IllegalArgumentException("No se pudo abrir el Word.");
        }
    }

    public static byte[] design(
            byte[] source, CertificateAssistantClient.Plan plan, Tenant tenant, byte[] logo) {
        boolean fresh = source == null;
        byte[] bytes = fresh ? WordCertificateModel.example() : source;
        WordCertificateModel.validate(bytes);
        try (var doc = new XWPFDocument(new ByteArrayInputStream(bytes));
                var out = new ByteArrayOutputStream()) {
            var zones = zones(doc);
            replace(
                    zones[0],
                    plan.heading(),
                    "CredentialAiHeading",
                    plan.font(),
                    ink(tenant.getPrimaryColor()),
                    true);
            replace(zones[1], plan.bodyText(), "CredentialAiBody", plan.font(), "1E293B", false);
            var section = doc.getDocument().getBody().getSectPr();
            if (section == null) section = doc.getDocument().getBody().addNewSectPr();
            var size = section.isSetPgSz() ? section.getPgSz() : section.addNewPgSz();
            boolean landscape = "LANDSCAPE".equals(plan.orientation());
            size.setW(BigInteger.valueOf(landscape ? 16838 : 11906));
            size.setH(BigInteger.valueOf(landscape ? 11906 : 16838));
            size.setOrient(landscape ? STPageOrientation.LANDSCAPE : STPageOrientation.PORTRAIT);
            if (fresh) {
                var alignment =
                        section.isSetVAlign() ? section.getVAlign() : section.addNewVAlign();
                alignment.setVal(
                        org.openxmlformats.schemas.wordprocessingml.x2006.main.STVerticalJc.CENTER);
                if (section.isSetPgBorders())
                    for (var border :
                            List.of(
                                    section.getPgBorders().getTop(),
                                    section.getPgBorders().getBottom(),
                                    section.getPgBorders().getLeft(),
                                    section.getPgBorders().getRight()))
                        if (border != null) border.setColor(tenant.getPrimaryColor().substring(1));
                for (var p : paragraphs(doc))
                    for (var r : p.getRuns()) r.setFontFamily(font(plan.font()));
                if (logo != null && logo.length > 0) {
                    var cursor = doc.getParagraphs().getFirst().getCTP().newCursor();
                    try {
                        var p = doc.insertNewParagraph(cursor);
                        p.setAlignment(ParagraphAlignment.CENTER);
                        int kind =
                                "image/jpeg".equals(tenant.getLogoContentType())
                                        ? Document.PICTURE_TYPE_JPEG
                                        : Document.PICTURE_TYPE_PNG;
                        var picture = javax.imageio.ImageIO.read(new ByteArrayInputStream(logo));
                        if (picture == null)
                            throw new IllegalArgumentException("El logo no es una imagen válida.");
                        double scale =
                                Math.min(70.0 / picture.getWidth(), 35.0 / picture.getHeight());
                        p.createRun()
                                .addPicture(
                                        new ByteArrayInputStream(logo),
                                        kind,
                                        "logo-institucional",
                                        Units.toEMU(picture.getWidth() * scale),
                                        Units.toEMU(picture.getHeight() * scale));
                        picture.flush();
                    } finally {
                        cursor.close();
                    }
                }
                if (tenant.getSignatoryName() != null && !tenant.getSignatoryName().isBlank()) {
                    var p = doc.createParagraph();
                    p.setAlignment(ParagraphAlignment.CENTER);
                    p.setSpacingAfter(0);
                    var run = p.createRun();
                    run.setFontFamily(font(plan.font()));
                    run.setFontSize(10);
                    run.setText(tenant.getSignatoryName());
                    if (tenant.getSignatoryTitle() != null) {
                        run.addBreak();
                        run.setText(tenant.getSignatoryTitle());
                    }
                }
            }
            doc.write(out);
            byte[] result = out.toByteArray();
            WordCertificateModel.validate(result);
            return result;
        } catch (IllegalArgumentException invalid) {
            throw invalid;
        } catch (Exception invalid) {
            throw new IllegalArgumentException(
                    "No se pudo adaptar el modelo. Revisa su estructura.");
        }
    }

    private static XWPFParagraph[] zones(XWPFDocument doc) {
        XWPFParagraph heading = null, body = null;
        for (var p : paragraphs(doc)) {
            if (marked(p, "CredentialAiHeading") || p.getText().strip().equals("{{documentType}}"))
                heading = unique(heading, p);
            if (marked(p, "CredentialAiBody") || p.getText().contains("{{programName}}"))
                body = unique(body, p);
        }
        if (heading == null
                || body == null
                || heading == body
                || body.getText().matches("(?s).*\\{\\{(?:studentName|verificationCode|qrCode)}}.*")
                || heading.getRuns().stream().anyMatch(r -> !r.getEmbeddedPictures().isEmpty())
                || body.getRuns().stream().anyMatch(r -> !r.getEmbeddedPictures().isEmpty()))
            throw new IllegalArgumentException(
                    "Para adaptar este Word coloca {{documentType}} en un párrafo de título y {{programName}} en un único párrafo de cuerpo, separados del nombre y del QR. El original se conserva.");
        return new XWPFParagraph[] {heading, body};
    }

    private static XWPFParagraph unique(XWPFParagraph old, XWPFParagraph current) {
        if (old != null)
            throw new IllegalArgumentException(
                    "El Word tiene varias zonas de adaptación. Conserva un solo título y un cuerpo con los marcadores indicados.");
        return current;
    }

    private static boolean marked(XWPFParagraph p, String name) {
        return p.getCTP().getBookmarkStartList().stream().anyMatch(b -> name.equals(b.getName()));
    }

    private static void replace(
            XWPFParagraph p, String text, String marker, String font, String color, boolean bold) {
        for (int i = p.getRuns().size() - 1; i >= 0; i--) p.removeRun(i);
        if (!marked(p, marker)) {
            var start = p.getCTP().addNewBookmarkStart();
            start.setName(marker);
            start.setId(BigInteger.valueOf(bold ? 900001 : 900002));
            p.getCTP().addNewBookmarkEnd().setId(start.getId());
        }
        var r = p.createRun();
        r.setFontFamily(font(font));
        r.setColor(color);
        r.setBold(bold);
        r.setFontSize(bold ? 24 : 12);
        var lines = text.split("\\R", -1);
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) r.addBreak();
            r.setText(lines[i]);
        }
    }

    private static List<XWPFParagraph> paragraphs(IBody body) {
        var result = new ArrayList<>(body.getParagraphs());
        for (var table : body.getTables())
            for (var row : table.getRows())
                for (var cell : row.getTableCells()) result.addAll(paragraphs(cell));
        return result;
    }

    private static String font(String value) {
        return "SANS".equals(value) ? "Liberation Sans" : "Liberation Serif";
    }

    private static String ink(String hex) {
        var color = java.awt.Color.decode(hex);
        double luminance =
                .2126 * linear(color.getRed() / 255.0)
                        + .7152 * linear(color.getGreen() / 255.0)
                        + .0722 * linear(color.getBlue() / 255.0);
        return (1.05 / (luminance + .05) >= 4.5) ? hex.substring(1) : "172554";
    }

    private static double linear(double c) {
        return c <= .04045 ? c / 12.92 : Math.pow((c + .055) / 1.055, 2.4);
    }
}
