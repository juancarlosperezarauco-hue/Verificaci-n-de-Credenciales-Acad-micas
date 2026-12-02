package bo.edu.uagrm.credenciales.mail;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Locale;

/** Test recipients must never escape through an authenticated external SMTP server. */
@Component
public class MailDeliveryPolicy {
    private final boolean external;

    public MailDeliveryPolicy(
            @Value("${app.mail.delivery-mode:${SMTP_DELIVERY_MODE:local}}") String mode) {
        if (!mode.equals("local") && !mode.equals("authenticated"))
            throw new IllegalArgumentException("Modo de entrega de correo inválido.");
        external = mode.equals("authenticated");
    }

    public boolean external() {
        return external;
    }

    public boolean permits(String recipient) {
        if (recipient == null || recipient.indexOf('\r') >= 0 || recipient.indexOf('\n') >= 0)
            return false;
        if (!external) return true;
        String domain =
                recipient.substring(recipient.lastIndexOf('@') + 1).toLowerCase(Locale.ROOT);
        return recipient.indexOf('@') > 0
                && !domain.equals("localhost")
                && domain.indexOf('.') > 0
                && java.util.List.of("example.com", "example.org", "example.net").stream()
                        .noneMatch(reserved ->
                                domain.equals(reserved) || domain.endsWith("." + reserved))
                && java.util.List.of("test", "invalid", "example", "localhost", "local").stream()
                        .noneMatch(tld -> domain.equals(tld) || domain.endsWith("." + tld));
    }
}
