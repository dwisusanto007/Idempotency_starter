package id.deliverai.idempotency.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

class IdempotencyStoreTest {

    private final Instant now = Instant.parse("2026-01-01T00:00:00Z");
    private final IdempotencyProperties props = new IdempotencyProperties(null, Duration.ofHours(24), Duration.ofSeconds(60), null, null);
    private IdempotencyRepository repo;
    private IdempotencyStore store;

    @BeforeEach
    void setUp() {
        repo = mock(IdempotencyRepository.class);
        store = new JpaIdempotencyStore(repo, props, Clock.fixed(now, ZoneOffset.UTC));
    }

    private IdempotencyRecord record(RecordStatus s, String fp, Instant lockedAt, Instant expiresAt) {
        var r = new IdempotencyRecord();
        r.setKey("k");
        r.setFingerprint(fp);
        r.setStatus(s);
        r.setLockedAt(lockedAt);
        r.setCreatedAt(lockedAt);
        r.setExpiresAt(expiresAt);
        r.setResponseStatus(201);
        r.setResponseContentType("application/json");
        r.setResponseBody("{\"id\":1}");
        return r;
    }

    @Test
    void unknownKeyIsAcquired() {
        when(repo.findById("k")).thenReturn(Optional.empty());
        assertThat(store.acquire("k", "fp")).isInstanceOf(AcquireResult.Acquired.class);
    }

    @Test
    void losingTheInsertRaceFallsBackToReadingTheWinner() {
        when(repo.findById("k")).thenReturn(Optional.empty())
                .thenReturn(Optional.of(record(RecordStatus.IN_PROGRESS, "fp", now, now.plusSeconds(100))));
        when(repo.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("dup"));
        when(repo.takeOverStale(anyString(), anyString(), any(), any(), any())).thenReturn(0);

        assertThat(store.acquire("k", "fp")).isInstanceOf(AcquireResult.InProgress.class);
    }

    @Test
    void completedRecordWithSameFingerprintIsReplayed() {
        when(repo.findById("k")).thenReturn(Optional.of(record(RecordStatus.COMPLETED, "fp", now, now.plusSeconds(100))));

        var res = store.acquire("k", "fp");

        assertThat(res).isEqualTo(new AcquireResult.Replay(201, "application/json", "{\"id\":1}"));
        verify(repo, never()).saveAndFlush(any());
    }

    @Test
    void differentFingerprintIsMismatch() {
        when(repo.findById("k")).thenReturn(Optional.of(record(RecordStatus.COMPLETED, "fp", now, now.plusSeconds(100))));
        assertThat(store.acquire("k", "other")).isInstanceOf(AcquireResult.Mismatch.class);
    }

    @Test
    void expiredRecordIsDeletedAndKeyReacquired() {
        when(repo.findById("k"))
                .thenReturn(Optional.of(record(RecordStatus.COMPLETED, "fp", now.minusSeconds(200), now.minusSeconds(1))))
                .thenReturn(Optional.empty());

        assertThat(store.acquire("k", "fp")).isInstanceOf(AcquireResult.Acquired.class);
        verify(repo).deleteIfExpired("k", now);
    }
}
