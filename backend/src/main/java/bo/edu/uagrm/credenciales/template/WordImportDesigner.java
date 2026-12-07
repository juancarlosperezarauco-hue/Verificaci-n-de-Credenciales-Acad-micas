package bo.edu.uagrm.credenciales.template;

import jakarta.validation.constraints.*;

import org.apache.poi.wp.usermodel.HeaderFooterType;
import org.apache.poi.xwpf.usermodel.*;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.*;
import org.w3c.dom.*;

import java.io.*;
import java.math.BigInteger;
import java.security.MessageDigest;
import java.util.*;
import java.util.regex.Pattern;

/** A source Word is parsed locally; only explicitly selected text zones can change. */
public final class WordImportDesigner {
    private static final String W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main";
    private static final Pattern TOKENS = Pattern.compile("\\{\\{([^{}]+)}}");

    private WordImportDesigner() {}

    public record Selection(
            @Min(0) int heading,
            @Min(0) int body,
            @Min(0) int studentName,
            @Min(0) Integer institutionName,
            @Min(0) Integer issueDate) {}

    public record Paragraph(int index, String text) {}

    public record Inspection(
            String sourceHash,
            String filename,
            String orientation,
            String font,
            List<Paragraph> paragraphs) {}

    public static Inspection inspect(byte[] source, String filename) {
        WordCertificateModel.validateStructure(source);
        try (var doc = open(source)) {
            var all = paragraphs(doc);
            var result = new ArrayList<Paragraph>();
            for (int i = 0; i < all.size(); i++) {
                var p = all.get(i);
                String text = p.getText().strip();
                if (!text.isBlank() && editable(p) && text.length() <= 2000)
                    result.add(new Paragraph(i, text));
            }
            if (result.size() < 3)
                throw invalid(
                        "El Word necesita párrafos editables separados para título, texto y"
                            + " estudiante. Los modelos compuestos solo por imágenes o cuadros de"
                            + " texto no se pueden adaptar de esta manera.");
            if (result.size() > 150)
                throw invalid(
                        "Selecciona un modelo de certificado breve, con hasta 150 párrafos"
                            + " editables.");
            String font =
                    result.stream()
                            .map(p -> all.get(p.index()))
                            .flatMap(p -> p.getRuns().stream())
                            .map(XWPFRun::getFontFamily)
                            .filter(Objects::nonNull)
                            .findFirst()
                            .orElse("Serif");
            return new Inspection(
                    hash(source),
                    filename,
                    orientation(doc),
                    font.toLowerCase(Locale.ROOT).matches(".*(sans|arial|calibri|aptos|verdana).*")
                            ? "SANS"
                            : "SERIF",
                    result);
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw invalid("No se pudo leer el Word adjunto.");
        }
    }

    public static Map<String, Object> context(
            byte[] source, Selection selection, boolean includeText) {
        check(source, selection);
        try (var doc = open(source)) {
            var all = paragraphs(doc);
            var inspection = inspect(source, "modelo.docx");
            Map<String, Object> context = new LinkedHashMap<>();
            context.put("orientation", inspection.orientation());
            context.put("font", inspection.font());
            if (includeText) {
                String name = all.get(selection.studentName()).getText().strip();
                context.put("heading", redact(all.get(selection.heading()).getText(), name, 180));
                context.put("bodyText", redact(all.get(selection.body()).getText(), name, 1500));
            }
            return context;
        } catch (IOException e) {
            throw invalid("No se pudo leer el Word adjunto.");
        }
    }

    public static void check(byte[] source, Selection selection) {
        if (selection == null)
            throw invalid("Selecciona el título, el texto y el nombre del estudiante.");
        var inspection = inspect(source, "modelo.docx");
        var allowed = new HashSet<Integer>();
        inspection.paragraphs().forEach(p -> allowed.add(p.index()));
        var chosen =
                new ArrayList<>(
                        List.of(selection.heading(), selection.body(), selection.studentName()));
        if (selection.institutionName() != null) chosen.add(selection.institutionName());
        if (selection.issueDate() != null) chosen.add(selection.issueDate());
        if (new HashSet<>(chosen).size() != chosen.size() || !allowed.containsAll(chosen))
            throw invalid("Elige un párrafo distinto y editable para cada dato del certificado.");
    }

    public static byte[] adapt(
            byte[] source,
            Selection selection,
            CertificateAssistantClient.Plan plan,
            boolean preserveFormat) {
        check(source, selection);
        try (var doc = open(source);
                var out = new ByteArrayOutputStream()) {
            var all = paragraphs(doc);
            replace(all.get(selection.heading()), plan.heading(), "CredentialAiHeading");
            replace(all.get(selection.body()), plan.bodyText(), "CredentialAiBody");
            replace(all.get(selection.studentName()), "{{studentName}}", null);
            if (selection.institutionName() != null)
                replace(all.get(selection.institutionName()), "{{institutionName}}", null);
            if (selection.issueDate() != null)
                replace(all.get(selection.issueDate()), "{{issueDate}}", null);
            if (!preserveFormat) {
                for (int index : List.of(selection.heading(), selection.body()))
                    for (var r : all.get(index).getRuns())
                        r.setFontFamily(
                                "SANS".equals(plan.font())
                                        ? "Liberation Sans"
                                        : "Liberation Serif");
                var section = doc.getDocument().getBody().getSectPr();
                if (section == null) section = doc.getDocument().getBody().addNewSectPr();
                var size = section.isSetPgSz() ? section.getPgSz() : section.addNewPgSz();
                boolean landscape = "LANDSCAPE".equals(plan.orientation());
                size.setW(BigInteger.valueOf(landscape ? 16838 : 11906));
                size.setH(BigInteger.valueOf(landscape ? 11906 : 16838));
                size.setOrient(
                        landscape ? STPageOrientation.LANDSCAPE : STPageOrientation.PORTRAIT);
            }
            addMissingFields(doc);
            doc.write(out);
            byte[] result = out.toByteArray();
            WordCertificateModel.validate(result);
            return result;
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw invalid("No se pudo adaptar el Word. Revisa las zonas seleccionadas.");
        }
    }

    private static void addMissingFields(XWPFDocument doc) {
        var tokens = new HashSet<String>();
        for (var p : paragraphs(doc)) {
            var matcher = TOKENS.matcher(p.getText());
            while (matcher.find()) tokens.add(matcher.group(1));
        }
        if (tokens.containsAll(
                Set.of("verificationCode", "qrCode", "issueDate", "additionalFields"))) return;
        var footer = doc.createFooter(HeaderFooterType.DEFAULT);
        var table = footer.createTable(1, 2);
        table.setWidth("100%");
        var borders = table.getCTTbl().getTblPr().addNewTblBorders();
        for (var border :
                List.of(
                        borders.addNewTop(),
                        borders.addNewBottom(),
                        borders.addNewLeft(),
                        borders.addNewRight(),
                        borders.addNewInsideH(),
                        borders.addNewInsideV())) border.setVal(STBorder.NONE);
        var left = table.getRow(0).getCell(0);
        var right = table.getRow(0).getCell(1);
        for (String token : List.of("additionalFields", "issueDate", "verificationCode"))
            if (!tokens.contains(token)) {
                var p = left.addParagraph();
                p.setSpacingAfter(0);
                var r = p.createRun();
                r.setFontFamily("Liberation Sans");
                r.setFontSize(8);
                r.setText(
                        (token.equals("issueDate")
                                        ? "Fecha: "
                                        : token.equals("verificationCode") ? "Código: " : "")
                                + "{{"
                                + token
                                + "}}");
            }
        if (!tokens.contains("qrCode")) {
            var p = right.addParagraph();
            p.setAlignment(ParagraphAlignment.RIGHT);
            p.setSpacingAfter(0);
            p.createRun().setText("{{qrCode}}");
        }
    }

    private static void replace(XWPFParagraph p, String value, String bookmark) {
        var texts = new ArrayList<Element>();
        collect(p.getCTP().getDomNode(), texts);
        if (texts.isEmpty()) throw invalid("La zona elegida no contiene texto editable.");
        for (var text : texts) value(text, "");
        // Retain paragraph/run properties and unrelated drawing/table nodes.
        value(texts.getFirst(), value.replaceAll("\\R", " "));
        texts.getFirst()
                .setAttributeNS("http://www.w3.org/XML/1998/namespace", "xml:space", "preserve");
        if (bookmark != null
                && !p.getCTP().getBookmarkStartList().stream()
                        .anyMatch(b -> bookmark.equals(b.getName()))) {
            var start = p.getCTP().addNewBookmarkStart();
            start.setName(bookmark);
            start.setId(BigInteger.valueOf(bookmark.endsWith("Heading") ? 900001 : 900002));
            p.getCTP().addNewBookmarkEnd().setId(start.getId());
        }
    }

    private static void value(Node node, String text) {
        while (node.hasChildNodes()) node.removeChild(node.getFirstChild());
        node.appendChild(node.getOwnerDocument().createTextNode(text));
    }

    private static void collect(Node node, List<Element> result) {
        if (node instanceof Element e
                && W.equals(e.getNamespaceURI())
                && "t".equals(e.getLocalName())) result.add(e);
        for (Node n = node.getFirstChild(); n != null; n = n.getNextSibling()) collect(n, result);
    }

    private static boolean editable(XWPFParagraph p) {
        return !complex(p.getCTP().getDomNode());
    }

    private static boolean complex(Node node) {
        if (Set.of("drawing", "pict", "txbxContent", "object", "hyperlink", "sdtContent")
                .contains(Objects.toString(node.getLocalName(), ""))) return true;
        for (Node child = node.getFirstChild(); child != null; child = child.getNextSibling())
            if (complex(child)) return true;
        return false;
    }

    private static List<XWPFParagraph> paragraphs(XWPFDocument doc) {
        var result = new ArrayList<XWPFParagraph>();
        add(doc, result);
        doc.getHeaderList().forEach(h -> add(h, result));
        doc.getFooterList().forEach(f -> add(f, result));
        return result;
    }

    private static void add(IBody body, List<XWPFParagraph> result) {
        for (var item : body.getBodyElements())
            if (item instanceof XWPFParagraph p) result.add(p);
            else if (item instanceof XWPFTable t)
                for (var row : t.getRows()) for (var cell : row.getTableCells()) add(cell, result);
    }

    private static XWPFDocument open(byte[] source) throws IOException {
        return new XWPFDocument(new ByteArrayInputStream(source));
    }

    private static String orientation(XWPFDocument doc) {
        var s = doc.getDocument().getBody().getSectPr();
        if (s == null || !s.isSetPgSz()) return "PORTRAIT";
        var size = s.getPgSz();
        return size.getW() != null
                        && size.getH() != null
                        && new BigInteger(size.getW().toString())
                                        .compareTo(new BigInteger(size.getH().toString()))
                                > 0
                ? "LANDSCAPE"
                : "PORTRAIT";
    }

    public static String hash(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (Exception e) {
            throw new IllegalStateException("No se pudo comprobar el archivo.");
        }
    }

    private static String redact(String text, String name, int maximum) {
        String result = text.strip();
        if (!name.isBlank())
            result = result.replaceAll("(?iu)" + Pattern.quote(name), "(nombre automático)");
        result =
                result.replace("{{studentName}}", "(nombre automático)")
                        .replace("{{verificationCode}}", "(código automático)")
                        .replace("{{qrCode}}", "(QR automático)");
        result =
                result.replaceAll("(?i)[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}", "(correo omitido)")
                        .replaceAll("\\b[0-9][0-9 .-]{5,}[0-9]\\b", "(dato omitido)");
        if (result.length() > maximum)
            throw invalid(
                    "El texto seleccionado es demasiado extenso. Reduce el párrafo o desactiva el"
                        + " uso del texto original.");
        return result;
    }

    private static IllegalArgumentException invalid(String message) {
        return new IllegalArgumentException(message);
    }
}
