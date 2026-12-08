package bo.edu.uagrm.credenciales.blockchain;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.integrations.blockchain.enabled", havingValue = "true")
public class AnchorWorker {
    private final AnchorProcessor processor;

    public AnchorWorker(AnchorProcessor processor) {
        this.processor = processor;
    }

    @Scheduled(
            fixedDelayString = "${app.integrations.blockchain.poll-ms:15000}",
            initialDelayString = "${app.integrations.blockchain.poll-ms:15000}")
    public void run() {
        processor.processNext();
    }
}
