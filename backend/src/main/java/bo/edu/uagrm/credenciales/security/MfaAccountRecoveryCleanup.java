package bo.edu.uagrm.credenciales.security;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name="app.security.maintenance-enabled",havingValue="true",matchIfMissing=true)
class MfaAccountRecoveryCleanup {
    private final MfaAccountRecoveryService service;
    MfaAccountRecoveryCleanup(MfaAccountRecoveryService service){this.service=service;}
    @Scheduled(initialDelay=3_600_000,fixedDelay=3_600_000)
    void cleanup(){service.cleanup();}
}
