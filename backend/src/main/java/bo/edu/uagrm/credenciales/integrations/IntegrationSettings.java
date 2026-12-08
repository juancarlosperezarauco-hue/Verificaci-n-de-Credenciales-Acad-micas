package bo.edu.uagrm.credenciales.integrations;

import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Component
public class IntegrationSettings {
    private final Environment env;

    public IntegrationSettings(Environment env) {
        this.env = env;
    }

    public String get(String key) {
        return env.getProperty("app.integrations." + key, "");
    }

    public boolean enabled(String key) {
        return env.getProperty("app.integrations." + key + ".enabled", Boolean.class, false);
    }

    public int number(String key, int fallback) {
        return env.getProperty("app.integrations." + key, Integer.class, fallback);
    }
}
