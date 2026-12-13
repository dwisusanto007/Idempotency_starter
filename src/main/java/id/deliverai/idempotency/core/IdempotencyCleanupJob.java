package id.deliverai.idempotency.core;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class IdempotencyCleanupJob {

    private final IdempotencyStore store;

    @Scheduled(fixedDelayString = "${idempotency.cleanup-interval:10m}", initialDelayString = "${idempotency.cleanup-interval:10m}")
    public void purge() {
        try {
            int n = store.purgeExpired();
            if (n > 0) {
                log.info("Purged {} expired idempotency records", n);
            }
        } catch (RuntimeException e) {
            log.error("Idempotency cleanup failed", e);
        }
    }
}
