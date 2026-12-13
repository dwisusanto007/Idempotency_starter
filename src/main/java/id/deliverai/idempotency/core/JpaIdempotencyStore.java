package id.deliverai.idempotency.core;

import java.time.Clock;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class JpaIdempotencyStore implements IdempotencyStore {

    private final IdempotencyRepository repository;
    private final IdempotencyProperties props;
    private final Clock clock;

    // Not @Transactional: a unique violation would mark an outer transaction rollback-only.
    @Override
    public AcquireResult acquire(String key, String fingerprint) {
        for (int attempt = 0; attempt < 3; attempt++) {
            Instant now = clock.instant();
            var existing = repository.findById(key).orElse(null);

            if (existing == null) {
                if (tryInsert(key, fingerprint, now)) {
                    return new AcquireResult.Acquired();
                }
                continue;
            }

            if (!existing.getExpiresAt().isAfter(now)) {
                repository.deleteIfExpired(key, now);
                continue;
            }
            if (!existing.getFingerprint().equals(fingerprint)) {
                return new AcquireResult.Mismatch();
            }
            if (existing.getStatus() == RecordStatus.COMPLETED) {
                return new AcquireResult.Replay(existing.getResponseStatus(),
                        existing.getResponseContentType(), existing.getResponseBody());
            }
            Instant staleBefore = now.minus(props.lockTimeout());
            if (repository.takeOverStale(key, fingerprint, now, staleBefore, now.plus(props.ttl())) == 1) {
                log.warn("Took over stale idempotency claim key={}", key);
                return new AcquireResult.Acquired();
            }
            return new AcquireResult.InProgress();
        }
        return new AcquireResult.InProgress();
    }

    @Override
    @Transactional
    public void complete(String key, int status, String contentType, String body) {
        Instant expiresAt = clock.instant().plus(props.ttl());
        int updated = repository.complete(key, status, contentType, body, expiresAt);
        if (updated == 0) {
            log.warn("Could not complete idempotency key={}: claim no longer ours", key);
        }
    }

    @Override
    @Transactional
    public void release(String key) {
        repository.releaseInProgress(key);
    }

    @Override
    @Transactional
    public int purgeExpired() {
        return repository.deleteAllExpired(clock.instant());
    }

    private boolean tryInsert(String key, String fingerprint, Instant now) {
        var rec = new IdempotencyRecord();
        rec.setKey(key);
        rec.setFingerprint(fingerprint);
        rec.setStatus(RecordStatus.IN_PROGRESS);
        rec.setCreatedAt(now);
        rec.setLockedAt(now);
        rec.setExpiresAt(now.plus(props.ttl()));
        try {
            repository.saveAndFlush(rec);
            return true;
        } catch (DataIntegrityViolationException e) {
            return false;
        }
    }
}
