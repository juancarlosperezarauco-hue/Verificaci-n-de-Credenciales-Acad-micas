package bo.edu.uagrm.credenciales.credential;

import bo.edu.uagrm.credenciales.storage.DocumentStoragePort;
import bo.edu.uagrm.credenciales.template.*;
import bo.edu.uagrm.credenciales.tenant.Tenant;

import com.google.zxing.*;
import com.google.zxing.qrcode.QRCodeWriter;
import com.lowagie.text.*;
import com.lowagie.text.pdf.*;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.Map;

import javax.imageio.ImageIO;

@Service
public class CredentialPdfService {
    private static final DateTimeFormatter DATE =
            DateTimeFormatter.ofPattern("dd/MM/yyyy").withZone(ZoneId.of("America/La_Paz"));
    private final DocumentStoragePort storage;
    private final bo.edu.uagrm.credenciales.storage.ManagedStorage models;
    private final WordPdfConverter converter;

    @Value("${app.frontend-url:http://localhost:4200}")
    private String frontendUrl;

    public CredentialPdfService(DocumentStoragePort storage) {
        this(storage, null, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public CredentialPdfService(
            DocumentStoragePort storage,
            bo.edu.uagrm.credenciales.storage.ManagedStorage models,
            WordPdfConverter converter) {
        this.storage = storage;
        this.models = models;
        this.converter = converter;
    }

    public byte[] generate(Credential credential) {
        return generate(credential, null, credential.getTitle(), false);
    }

    public byte[] generate(
            Credential c, DocumentTemplate template, String program, boolean preview) {
        Tenant t = c.getTenant();
        if (template != null && template.getWordObjectKey() != null)
            return word(c, template, program, preview);
        Color primary = Color.decode(t.getPrimaryColor()),
                accent = Color.decode(t.getAccentColor());
        Color primaryInk = readableInk(primary), accentInk = readableInk(accent);
        var page =
                template != null && template.getOrientation().equals("PORTRAIT")
                        ? PageSize.A4
                        : PageSize.A4.rotate();
        var output = new ByteArrayOutputStream();
        var document = new Document(page, 36, 36, 30, 30);
        var writer = PdfWriter.getInstance(document, output);
        document.open();
        var values =
                Map.of(
                        "studentName",
                        c.getHolderName(),
                        "institutionName",
                        t.getName(),
                        "programName",
                        c.getActivityName() == null ? program : c.getActivityName(),
                        "documentTitle",
                        c.getTitle(),
                        "issueDate",
                        DATE.format(c.getCreatedAt()),
                        "verificationCode",
                        c.getVerificationCode());
        var frame = new PdfPTable(1);
        frame.setTotalWidth(page.getWidth() - 72);
        frame.setLockedWidth(true);
        var body = new PdfPCell();
        body.setPadding(20);
        body.setBorderWidth(2);
        body.setBorderColor(primary);
        body.setMinimumHeight(page.getHeight() - 60);
        body.setVerticalAlignment(Element.ALIGN_MIDDLE);
        if (t.getLogoObjectKey() != null)
            try {
                var logo = Image.getInstance(storage.load(t.getLogoObjectKey()));
                logo.scaleToFit(80, 45);
                logo.setAlignment(Image.ALIGN_CENTER);
                body.addElement(logo);
            } catch (Exception ignored) {
            }
        body.addElement(center(t.getName(), 18, Font.BOLD, primaryInk, 4));
        body.addElement(
                center(
                        template == null
                                ? c.getCredentialType()
                                : TemplateService.render(template.getHeading(), values),
                        24,
                        Font.BOLD,
                        primaryInk,
                        8));
        body.addElement(
                center("Se otorga el presente documento a", 12, Font.NORMAL, Color.DARK_GRAY, 8));
        body.addElement(center(c.getHolderName(), 22, Font.BOLD, accentInk, 7));
        body.addElement(
                center(
                        template == null
                                ? c.getActivityName() == null
                                        ? "Por " + c.getTitle()
                                        : "Por su participación en «"
                                                + c.getActivityName()
                                                + "»."
                                                + (c.getTitle().equals(c.getActivityName())
                                                        ? ""
                                                        : " " + c.getTitle())
                                : TemplateService.render(template.getBodyText(), values),
                        12,
                        Font.NORMAL,
                        Color.DARK_GRAY,
                        8));
        for (var field : c.getAdditionalFields())
            body.addElement(
                    center(
                            field.label() + ": " + field.value(),
                            10,
                            Font.NORMAL,
                            Color.DARK_GRAY,
                            3));
        var footer = new PdfPTable(new float[] {1, 2, 1});
        footer.setWidthPercentage(100);
        footer.setSpacingBefore(16);
        footer.addCell(footerCell("Fecha\n" + DATE.format(c.getCreatedAt())));
        footer.addCell(
                footerCell(
                        (t.getSignatoryName() == null ? t.getName() : t.getSignatoryName())
                                + "\n"
                                + (t.getSignatoryTitle() == null
                                        ? "Representante institucional"
                                        : t.getSignatoryTitle())));
        var qr = new PdfPCell();
        qr.setBorder(Rectangle.NO_BORDER);
        qr.setHorizontalAlignment(Element.ALIGN_CENTER);
        try {
            var matrix =
                    new QRCodeWriter()
                            .encode(
                                    frontendUrl.replaceAll("/$", "")
                                            + "/verify/"
                                            + c.getVerificationCode(),
                                    BarcodeFormat.QR_CODE,
                                    180,
                                    180,
                                    Map.of(EncodeHintType.MARGIN, 2));
            var image =
                    new BufferedImage(
                            matrix.getWidth(), matrix.getHeight(), BufferedImage.TYPE_INT_RGB);
            for (int x = 0; x < matrix.getWidth(); x++)
                for (int y = 0; y < matrix.getHeight(); y++)
                    image.setRGB(x, y, matrix.get(x, y) ? 0xff000000 : 0xffffffff);
            var png = new ByteArrayOutputStream();
            ImageIO.write(image, "png", png);
            var qrImage = Image.getInstance(png.toByteArray());
            qrImage.scaleToFit(62, 62);
            qrImage.setAlignment(Image.ALIGN_CENTER);
            qr.addElement(qrImage);
            image.flush();
        } catch (Exception e) {
            throw new IllegalStateException("No se pudo generar el QR del PDF.");
        }
        footer.addCell(qr);
        body.addElement(footer);
        body.addElement(
                center(
                        "Código de verificación: " + c.getVerificationCode(),
                        9,
                        Font.NORMAL,
                        Color.GRAY,
                        6));
        if (preview) body.addElement(center("MUESTRA - SIN VALIDEZ", 13, Font.BOLD, Color.RED, 6));
        frame.addCell(body);
        if (frame.getTotalHeight() > page.getHeight() - 60) {
            throw new IllegalArgumentException(
                    "El contenido no cabe en una página. Reduce el texto de la plantilla y"
                        + " previsualiza otra vez.");
        }
        document.add(frame);
        document.close();
        return output.toByteArray();
    }

    /** Keep the brand hue while ensuring readable text against white paper. */
    private byte[] word(Credential c, DocumentTemplate template, String program, boolean preview) {
        return generateWord(c, models.load(template.getWordObjectKey()), program, preview);
    }

    /** Preview a locally constructed model without storing a template or credential. */
    public byte[] generateWord(Credential c, byte[] model, String program, boolean preview) {
        var values =
                Map.of(
                        "studentName",
                        c.getHolderName(),
                        "documentType",
                        switch (c.getCredentialType()) {
                            case "CERTIFICADO" -> "Certificado";
                            case "DIPLOMA" -> "Diploma";
                            case "RECONOCIMIENTO" -> "Reconocimiento";
                            case "CONSTANCIA" -> "Constancia";
                            case "TITULO" -> "Título";
                            default -> c.getCredentialType();
                        },
                        "institutionName",
                        c.getTenant().getName(),
                        "programName",
                        c.getActivityName() == null ? program : c.getActivityName(),
                        "documentTitle",
                        c.getTitle(),
                        "issueDate",
                        DATE.format(c.getCreatedAt()),
                        "verificationCode",
                        c.getVerificationCode(),
                        "additionalFields",
                        c.getAdditionalFields().stream()
                                .map(f -> f.label() + ": " + f.value())
                                .collect(java.util.stream.Collectors.joining("\n")));
        byte[] pdf =
                converter.convert(
                        WordCertificateModel.personalize(
                                model, values, qr(c.getVerificationCode())));
        if (!preview) return pdf;
        try (var reader = new PdfReader(pdf);
                var output = new ByteArrayOutputStream()) {
            var stamp = new PdfStamper(reader, output);
            var size = reader.getPageSize(1);
            var canvas = stamp.getOverContent(1);
            canvas.saveState();
            var state = new PdfGState();
            state.setFillOpacity(.65f);
            canvas.setGState(state);
            ColumnText.showTextAligned(
                    canvas,
                    Element.ALIGN_CENTER,
                    new Phrase(
                            "MUESTRA - SIN VALIDEZ",
                            FontFactory.getFont(FontFactory.HELVETICA, 20, Font.BOLD, Color.RED)),
                    size.getWidth() / 2,
                    size.getHeight() / 2,
                    30);
            canvas.restoreState();
            stamp.close();
            return output.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException("No se pudo preparar la vista previa del Word.");
        }
    }

    private byte[] qr(String code) {
        try {
            var matrix =
                    new QRCodeWriter()
                            .encode(
                                    frontendUrl.replaceAll("/$", "") + "/verify/" + code,
                                    BarcodeFormat.QR_CODE,
                                    240,
                                    240,
                                    Map.of(EncodeHintType.MARGIN, 2));
            var image = new BufferedImage(240, 240, BufferedImage.TYPE_INT_RGB);
            for (int x = 0; x < 240; x++)
                for (int y = 0; y < 240; y++)
                    image.setRGB(x, y, matrix.get(x, y) ? 0xff000000 : 0xffffffff);
            var out = new ByteArrayOutputStream();
            ImageIO.write(image, "png", out);
            image.flush();
            return out.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException("No se pudo generar el QR del certificado.");
        }
    }

    static Color readableInk(Color brand) {
        Color ink = brand;
        for (int i = 0; i < 32; i++) {
            double luminance =
                    0.2126 * linear(ink.getRed())
                            + 0.7152 * linear(ink.getGreen())
                            + 0.0722 * linear(ink.getBlue());
            if (1.05 / (luminance + 0.05) >= 4.5) return ink;
            ink =
                    new Color(
                            (int) (ink.getRed() * 0.82),
                            (int) (ink.getGreen() * 0.82),
                            (int) (ink.getBlue() * 0.82));
        }
        return Color.BLACK;
    }

    private static double linear(int channel) {
        double value = channel / 255.0;
        return value <= 0.04045 ? value / 12.92 : Math.pow((value + 0.055) / 1.055, 2.4);
    }

    private Paragraph center(String text, float size, int style, Color color, float before) {
        var p = new Paragraph(text, FontFactory.getFont(FontFactory.HELVETICA, size, style, color));
        p.setAlignment(Element.ALIGN_CENTER);
        p.setSpacingBefore(before);
        return p;
    }

    private PdfPCell footerCell(String text) {
        var c = new PdfPCell(new Phrase(text, FontFactory.getFont(FontFactory.HELVETICA, 10)));
        c.setBorder(Rectangle.NO_BORDER);
        c.setHorizontalAlignment(Element.ALIGN_CENTER);
        c.setVerticalAlignment(Element.ALIGN_MIDDLE);
        c.setPadding(8);
        return c;
    }
}
