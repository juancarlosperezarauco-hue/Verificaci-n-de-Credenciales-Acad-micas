package bo.edu.uagrm.credenciales.mail;

import jakarta.mail.internet.InternetAddress;

import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

import java.util.List;
import java.util.Set;

/** External delivery must not silently fall back to an unencrypted local mail setup. */
@Configuration
public class AuthenticatedMailConfiguration {
    @Bean
    static BeanFactoryPostProcessor validateAuthenticatedMail(Environment env) {
        return factory -> {
            if (!"authenticated"
                    .equals(
                            env.getProperty(
                                    "app.mail.delivery-mode",
                                    env.getProperty("SMTP_DELIVERY_MODE", "local")))) return;
            for (String key :
                    List.of(
                            "spring.mail.host",
                            "spring.mail.username",
                            "spring.mail.password",
                            "app.mail-from"))
                if (env.getProperty(key, "").isBlank())
                    throw new IllegalStateException(
                            "Falta configuración de correo autenticado: " + key);
            for (String key :
                    List.of(
                            "mail.smtp.auth",
                            "mail.smtp.starttls.enable",
                            "mail.smtp.starttls.required",
                            "mail.smtp.ssl.checkserveridentity"))
                if (!env.getProperty("spring.mail.properties." + key, Boolean.class, false))
                    throw new IllegalStateException(
                            "El correo autenticado requiere STARTTLS y validación del servidor.");
            if (env.getProperty("spring.mail.properties.mail.debug", Boolean.class, false)
                    || env.getProperty(
                            "spring.mail.properties.mail.debug.auth", Boolean.class, false))
                throw new IllegalStateException("Desactiva el registro de depuración de correo.");
            String host = env.getProperty("spring.mail.host").toLowerCase(java.util.Locale.ROOT);
            if (Set.of("localhost", "127.0.0.1", "::1", "mailpit").contains(host))
                throw new IllegalStateException("Configura un proveedor SMTP externo.");
            try {
                String from = env.getProperty("app.mail-from");
                var address = new InternetAddress(from, true);
                address.validate();
                if (!from.equals(address.getAddress())
                        || !new MailDeliveryPolicy("authenticated").permits(from))
                    throw new IllegalArgumentException();
            } catch (Exception invalid) {
                throw new IllegalStateException("Configura una dirección de remitente válida.");
            }
        };
    }
}
