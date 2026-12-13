package id.deliverai.idempotency.core;

import java.time.Duration;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "idempotency")
public record IdempotencyProperties(
        String headerName,
        Duration ttl,
        Duration lockTimeout,
        Set<String> methods,
        Duration cleanupInterval) {

    public IdempotencyProperties {
        headerName = headerName == null ? "Idempotency-Key" : headerName;
        ttl = ttl == null ? Duration.ofHours(24) : ttl;
        lockTimeout = lockTimeout == null ? Duration.ofSeconds(60) : lockTimeout;
        methods = methods == null || methods.isEmpty() ? Set.of("POST", "PATCH") : methods;
        cleanupInterval = cleanupInterval == null ? Duration.ofMinutes(10) : cleanupInterval;
    }
}
