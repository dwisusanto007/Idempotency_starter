package id.deliverai.idempotency.core;

import java.time.Instant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface IdempotencyRepository extends JpaRepository<IdempotencyRecord, String> {

    @Transactional
    @Modifying
    @Query("delete from IdempotencyRecord r where r.key = :key and r.expiresAt <= :now")
    int deleteIfExpired(@Param("key") String key, @Param("now") Instant now);

    @Transactional
    @Modifying
    @Query("""
            update IdempotencyRecord r
               set r.lockedAt = :now, r.fingerprint = :fingerprint, r.expiresAt = :expiresAt
             where r.key = :key and r.status = id.deliverai.idempotency.core.RecordStatus.IN_PROGRESS
               and r.lockedAt <= :staleBefore
            """)
    int takeOverStale(@Param("key") String key, @Param("fingerprint") String fingerprint,
                      @Param("now") Instant now, @Param("staleBefore") Instant staleBefore,
                      @Param("expiresAt") Instant expiresAt);

    @Transactional
    @Modifying
    @Query("""
            update IdempotencyRecord r
               set r.status = id.deliverai.idempotency.core.RecordStatus.COMPLETED,
                   r.responseStatus = :status, r.responseContentType = :contentType, r.responseBody = :body,
                   r.expiresAt = :expiresAt
             where r.key = :key and r.status = id.deliverai.idempotency.core.RecordStatus.IN_PROGRESS
            """)
    int complete(@Param("key") String key, @Param("status") int status, @Param("contentType") String contentType,
                 @Param("body") String body, @Param("expiresAt") Instant expiresAt);

    @Transactional
    @Modifying
    @Query("delete from IdempotencyRecord r where r.key = :key and r.status = id.deliverai.idempotency.core.RecordStatus.IN_PROGRESS")
    int releaseInProgress(@Param("key") String key);

    @Transactional
    @Modifying
    @Query("delete from IdempotencyRecord r where r.expiresAt <= :now")
    int deleteAllExpired(@Param("now") Instant now);
}
