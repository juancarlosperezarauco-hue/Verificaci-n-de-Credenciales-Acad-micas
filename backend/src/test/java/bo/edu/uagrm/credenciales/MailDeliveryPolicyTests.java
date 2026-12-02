package bo.edu.uagrm.credenciales;

import static org.junit.jupiter.api.Assertions.*;

import bo.edu.uagrm.credenciales.mail.*;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class MailDeliveryPolicyTests {
    @Test
    void externalDeliveryRejectsReservedDomainsAndHeaderInjection() {
        var policy = new MailDeliveryPolicy("authenticated");
        for (String value :
                new String[] {
                    "a@demo.test",
                    "a@pruebas.invalid",
                    "a@localhost",
                    "a@sub.example.com",
                    "a@example.org",
                    "a@example.net",
                    "a@org.local",
                    "a@example",
                    "a@domain.example",
                    "a@host.localhost",
                    "user",
                    "x@valid.com\r\nBcc:bad@gmail.com"
                }) assertFalse(policy.permits(value), value);
        assertTrue(policy.permits("persona@gmail.com"));
        assertTrue(policy.permits("persona@institucion.edu.bo"));
        assertTrue(new MailDeliveryPolicy("local").permits("a@demo.test"));
        assertThrows(IllegalArgumentException.class, () -> new MailDeliveryPolicy("typo"));
    }

    private ApplicationContextRunner valid() {
        return new ApplicationContextRunner()
                .withUserConfiguration(AuthenticatedMailConfiguration.class)
                .withPropertyValues(
                        "SMTP_DELIVERY_MODE=authenticated",
                        "spring.mail.host=smtp.gmail.com",
                        "spring.mail.username=persona@gmail.com",
                        "spring.mail.password=disposable-test-only",
                        "app.mail-from=persona@gmail.com",
                        "spring.mail.properties.mail.smtp.auth=true",
                        "spring.mail.properties.mail.smtp.starttls.enable=true",
                        "spring.mail.properties.mail.smtp.starttls.required=true",
                        "spring.mail.properties.mail.smtp.ssl.checkserveridentity=true");
    }

    @Test
    void authenticatedConfigurationFailsClosedForMissingTlsCredentialsOrDebugLogging() {
        valid().run(context -> assertNull(context.getStartupFailure()));
        for (String property :
                new String[] {
                    "spring.mail.password=",
                    "spring.mail.host=mailpit",
                    "spring.mail.properties.mail.smtp.starttls.required=false",
                    "spring.mail.properties.mail.smtp.ssl.checkserveridentity=false",
                    "spring.mail.properties.mail.smtp.auth=false",
                    "app.mail-from=a@demo.test",
                    "spring.mail.properties.mail.debug.auth=true"
                }) {
            valid().withPropertyValues(property)
                    .run(context -> assertNotNull(context.getStartupFailure(), property));
        }
        new ApplicationContextRunner()
                .withUserConfiguration(AuthenticatedMailConfiguration.class)
                .run(context -> assertNull(context.getStartupFailure()));
    }
}
