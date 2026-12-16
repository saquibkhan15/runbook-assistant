package com.runbookassistant.ingest;

import com.runbookassistant.config.AssistantProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Brings the index up to date when the app starts. Fails soft: the last good index stays usable. */
@Component
public class StartupIngestion {

    private static final Logger log = LoggerFactory.getLogger(StartupIngestion.class);

    private final IngestionService ingestion;
    private final AssistantProperties props;

    public StartupIngestion(IngestionService ingestion, AssistantProperties props) {
        this.ingestion = ingestion;
        this.props = props;
    }

    @Order(0)
    @EventListener(ApplicationReadyEvent.class)
    public void ingestOnStartup() {
        if (!props.ingestOnStartup()) return;
        try {
            ingestion.ingest();
        } catch (Exception e) {
            log.error("Startup ingestion failed; the previous index (if any) is unchanged. Cause: {}", e.getMessage());
        }
    }
}
