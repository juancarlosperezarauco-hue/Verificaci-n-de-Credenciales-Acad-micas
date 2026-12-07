package bo.edu.uagrm.credenciales.template;

import org.apache.poi.util.Units;
import org.apache.poi.xwpf.usermodel.*;
import org.w3c.dom.*;

import java.io.*;
import java.util.*;
import java.util.regex.Pattern;
import java.util.zip.*;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

/** Bounded DOCX input and run-aware replacement. Uploaded packages never reach a shell. */
public final class WordCertificateModel {
    public static final int MAX_BYTES = 5 * 1024 * 1024;
    public static final String MIME =
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
    public static final Set<String> VARIABLES =
            Set.of(
                    "studentName",
                    "institutionName",
                    "programName",
                    "documentTitle",
                    "documentType",
                    "issueDate",
                    "verificationCode",
                    "additionalFields",
                    "qrCode");
    private static final String W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main";
    private static final Pattern TOKEN = Pattern.compile("\\{\\{([^{}]+)}}");

    private WordCertificateModel() {}

    public static void validate(byte[] bytes) {
        validate(bytes, true);
    }

    /** Inspect a safe package before its selected text is converted to automatic fields. */
    public static void validateStructure(byte[] bytes) {
        validate(bytes, false);
    }

    private static void validate(byte[] bytes, boolean requireVariables) {
        if (bytes == null || bytes.length < 20 || bytes.length > MAX_BYTES)
            throw invalid("Selecciona un Word .docx de hasta 5 MiB.");
        Set<String> names = new HashSet<>(), found = new HashSet<>();
        long total = 0;
        boolean main = false;
        try (var zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            ZipEntry entry;
            int count = 0;
            while ((entry = zip.getNextEntry()) != null) {
                String name = entry.getName(), lower = name.toLowerCase(Locale.ROOT);
                if (++count > 300
                        || !names.add(name)
                        || name.contains("..")
                        || name.startsWith("/")
                        || name.contains("\\")) throw invalid("Estructura Word no admitida.");
                if (entry.isDirectory()) continue;
                if (lower.contains("vbaproject")
                        || lower.contains("embeddings/")
                        || lower.contains("activex/")
                        || lower.endsWith(".bin"))
                    throw invalid("El Word debe estar libre de macros y objetos incrustados.");
                byte[] content = zip.readNBytes(12 * 1024 * 1024 + 1);
                total += content.length;
                if (content.length > 12 * 1024 * 1024 || total > 20 * 1024 * 1024)
                    throw invalid("El contenido descomprimido del Word es demasiado grande.");
                if (lower.endsWith(".xml") || lower.endsWith(".rels")) {
                    var factory = DocumentBuilderFactory.newInstance();
                    factory.setNamespaceAware(true);
                    factory.setFeature(
                            "http://apache.org/xml/features/disallow-doctype-decl", true);
                    factory.setFeature(
                            "http://xml.org/sax/features/external-general-entities", false);
                    factory.setFeature(
                            "http://xml.org/sax/features/external-parameter-entities", false);
                    factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
                    factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
                    var doc = factory.newDocumentBuilder().parse(new ByteArrayInputStream(content));
                    var all = doc.getElementsByTagName("*");
                    for (int i = 0; i < all.getLength(); i++) {
                        var node = (Element) all.item(i);
                        String local = node.getLocalName();
                        if ("External".equalsIgnoreCase(node.getAttribute("TargetMode"))
                                || ("Relationship".equals(local)
                                        && node.getAttribute("Target")
                                                .matches(
                                                        "(?i)^(?:[a-z][a-z0-9+.-]*:|//|\\\\\\\\).*$")))
                            throw invalid(
                                    "El Word contiene vínculos o imágenes externas. Incrústalos o"
                                        + " elimínalos.");
                        if (Set.of(
                                        "altChunk",
                                        "object",
                                        "instrText",
                                        "fldChar",
                                        "subDoc",
                                        "ins",
                                        "del",
                                        "moveFrom",
                                        "moveTo")
                                .contains(local))
                            throw invalid(
                                    "El Word contiene campos dinámicos u objetos no admitidos."
                                        + " Conviértelos a texto.");
                        if ("Override".equals(local)
                                && node.getAttribute("ContentType")
                                        .toLowerCase(Locale.ROOT)
                                        .contains("macroenabled"))
                            throw invalid("No se admiten macros.");
                    }
                    if (name.equals("word/document.xml")) main = true;
                    var paragraphs = doc.getElementsByTagNameNS(W, "p");
                    for (int i = 0; i < paragraphs.getLength(); i++) {
                        var p = (Element) paragraphs.item(i);
                        String text = text(p);
                        var matcher = TOKEN.matcher(text);
                        while (matcher.find()) {
                            String key = matcher.group(1);
                            if (requireVariables && !VARIABLES.contains(key))
                                throw invalid("Marcador Word desconocido: " + key);
                            if (!name.matches("word/(document|header[0-9]+|footer[0-9]+)\\.xml"))
                                throw invalid(
                                        "Coloca los marcadores en el documento, encabezado o pie de"
                                            + " página.");
                            for (Node parent = p.getParentNode();
                                    parent != null;
                                    parent = parent.getParentNode())
                                if ("txbxContent".equals(parent.getLocalName())
                                        || "sdtContent".equals(parent.getLocalName()))
                                    throw invalid(
                                            "Coloca los marcadores en párrafos o tablas normales,"
                                                + " fuera de cuadros de texto y controles.");
                            if (key.equals("qrCode") && !text.strip().equals("{{qrCode}}"))
                                throw invalid(
                                        "El marcador {{qrCode}} debe ocupar un párrafo propio.");
                            found.add(key);
                        }
                        String rest = TOKEN.matcher(text).replaceAll("");
                        if (requireVariables && (rest.contains("{{") || rest.contains("}}")))
                            throw invalid("Un marcador Word está incompleto.");
                    }
                } else if (!lower.matches(".*\\.(png|jpg|jpeg|gif|emf|wmf)"))
                    throw invalid("El Word contiene un componente no admitido.");
            }
            if (!main || !names.contains("[Content_Types].xml"))
                throw invalid("El archivo no es un DOCX válido.");
            if (requireVariables
                    && !found.containsAll(Set.of("studentName", "verificationCode", "qrCode")))
                throw invalid(
                        "Incluye {{studentName}}, {{verificationCode}} y {{qrCode}} en el modelo"
                            + " Word.");
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw invalid("No se pudo leer el modelo Word. Guarda una copia como .docx.");
        }
    }

    private static String text(Element paragraph) {
        var nodes = paragraph.getElementsByTagNameNS(W, "t");
        var out = new StringBuilder();
        for (int i = 0; i < nodes.getLength(); i++) out.append(nodes.item(i).getTextContent());
        return out.toString();
    }

    public static byte[] personalize(byte[] model, Map<String, String> values, byte[] qr) {
        validate(model);
        try (var doc = new XWPFDocument(new ByteArrayInputStream(model));
                var out = new ByteArrayOutputStream()) {
            Set<String> rendered = new HashSet<>();
            render(doc, values, qr, rendered);
            for (var header : doc.getHeaderList()) render(header, values, qr, rendered);
            for (var footer : doc.getFooterList()) render(footer, values, qr, rendered);
            if (!values.getOrDefault("additionalFields", "").isBlank()
                    && !rendered.contains("additionalFields"))
                throw invalid(
                        "Agrega {{additionalFields}} al Word para incluir los datos adicionales"
                            + " seleccionados.");
            doc.write(out);
            return out.toByteArray();
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("No se pudo personalizar el modelo Word.", e);
        }
    }

    private static void render(
            IBody body, Map<String, String> values, byte[] qr, Set<String> rendered)
            throws Exception {
        for (var p : List.copyOf(body.getParagraphs())) {
            var texts = new ArrayList<Element>();
            collectTexts(p.getCTP().getDomNode(), texts);
            String source =
                    texts.stream().map(WordCertificateModel::value).reduce("", String::concat);
            if (source.strip().equals("{{additionalFields}}")
                    && values.getOrDefault("additionalFields", "").isBlank()) {
                rendered.add("additionalFields");
                var node = p.getCTP().getDomNode();
                node.getParentNode().removeChild(node);
                continue;
            }
            if (source.strip().equals("{{qrCode}}")) {
                texts.forEach(t -> value(t, ""));
                p.createRun()
                        .addPicture(
                                new ByteArrayInputStream(qr),
                                org.apache.poi.xwpf.usermodel.Document.PICTURE_TYPE_PNG,
                                "verificacion.png",
                                Units.toEMU(70),
                                Units.toEMU(70));
                continue;
            }
            // Work backwards so offsets from the original text remain valid across split runs.
            var matches = new ArrayList<int[]>();
            var keys = new ArrayList<String>();
            var matcher = TOKEN.matcher(source);
            while (matcher.find()) {
                matches.add(new int[] {matcher.start(), matcher.end()});
                keys.add(matcher.group(1));
                rendered.add(matcher.group(1));
            }
            for (int m = matches.size() - 1; m >= 0; m--) {
                int start = matches.get(m)[0], end = matches.get(m)[1], offset = 0;
                for (var t : texts) {
                    String current = value(t);
                    int next = offset + current.length();
                    if (offset < end && next > start) {
                        int from = Math.max(0, start - offset),
                                to = Math.min(current.length(), end - offset);
                        String replacement =
                                start >= offset && start < next
                                        ? values.getOrDefault(keys.get(m), "")
                                        : "";
                        value(t, current.substring(0, from) + replacement + current.substring(to));
                        t.setAttributeNS(XMLConstants.XML_NS_URI, "xml:space", "preserve");
                    }
                    offset = next;
                }
            }
            // Word requires explicit line breaks, not newline characters inside w:t.
            for (var t : texts)
                if (value(t).contains("\n")) {
                    String[] lines = value(t).split("\n", -1);
                    value(t, lines[0]);
                    Node after = t;
                    for (int i = 1; i < lines.length; i++) {
                        var br = t.getOwnerDocument().createElementNS(W, "w:br");
                        after.getParentNode().insertBefore(br, after.getNextSibling());
                        var next = t.cloneNode(false);
                        value(next, lines[i]);
                        br.getParentNode().insertBefore(next, br.getNextSibling());
                        after = next;
                    }
                }
        }
        for (var table : body.getTables())
            for (var row : table.getRows())
                for (var cell : row.getTableCells()) render(cell, values, qr, rendered);
    }

    private static String value(Node node) {
        var out = new StringBuilder();
        for (Node c = node.getFirstChild(); c != null; c = c.getNextSibling())
            if (c.getNodeType() == Node.TEXT_NODE || c.getNodeType() == Node.CDATA_SECTION_NODE)
                out.append(c.getNodeValue());
        return out.toString();
    }

    private static void value(Node node, String text) {
        while (node.hasChildNodes()) node.removeChild(node.getFirstChild());
        node.appendChild(node.getOwnerDocument().createTextNode(text));
    }

    private static void collectTexts(Node node, List<Element> out) {
        if (W.equals(node.getNamespaceURI()) && "t".equals(node.getLocalName()))
            out.add((Element) node);
        for (Node child = node.getFirstChild(); child != null; child = child.getNextSibling())
            collectTexts(child, out);
    }

    public static byte[] example() {
        try (var doc = new XWPFDocument();
                var out = new ByteArrayOutputStream()) {
            var section = doc.getDocument().getBody().addNewSectPr();
            var page = section.addNewPgSz();
            page.setW(java.math.BigInteger.valueOf(16838));
            page.setH(java.math.BigInteger.valueOf(11906));
            page.setOrient(
                    org.openxmlformats.schemas.wordprocessingml.x2006.main.STPageOrientation
                            .LANDSCAPE);
            var margins = section.addNewPgMar();
            margins.setTop(java.math.BigInteger.valueOf(720));
            margins.setBottom(java.math.BigInteger.valueOf(720));
            margins.setLeft(java.math.BigInteger.valueOf(1080));
            margins.setRight(java.math.BigInteger.valueOf(1080));
            var borders = section.addNewPgBorders();
            for (var border :
                    List.of(
                            borders.addNewTop(),
                            borders.addNewBottom(),
                            borders.addNewLeft(),
                            borders.addNewRight())) {
                border.setVal(
                        org.openxmlformats.schemas.wordprocessingml.x2006.main.STBorder.SINGLE);
                border.setColor("1E40AF");
                border.setSz(java.math.BigInteger.valueOf(12));
                border.setSpace(java.math.BigInteger.valueOf(18));
            }
            String[] lines = {
                "{{institutionName}}",
                "{{documentType}}",
                "{{documentTitle}}",
                "Se otorga a",
                "{{studentName}}",
                "Por su participación en {{programName}}",
                "{{additionalFields}}",
                "Fecha: {{issueDate}}",
                "{{qrCode}}",
                "Código: {{verificationCode}}"
            };
            for (int i = 0; i < lines.length; i++) {
                var p = doc.createParagraph();
                p.setAlignment(ParagraphAlignment.CENTER);
                p.setSpacingAfter(80);
                var run = p.createRun();
                run.setFontFamily("Liberation Serif");
                boolean emphasized =
                        lines[i].equals("{{documentType}}") || lines[i].equals("{{studentName}}");
                run.setFontSize(emphasized ? 24 : 12);
                run.setBold(emphasized);
                run.setColor(i == 1 ? "1E40AF" : "1E293B");
                run.setText(lines[i]);
            }
            doc.write(out);
            return out.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException("No se pudo crear el Word de ejemplo.");
        }
    }

    private static IllegalArgumentException invalid(String message) {
        return new IllegalArgumentException(message);
    }
}
