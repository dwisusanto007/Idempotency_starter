package id.deliverai.idempotency.core;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// The client key is the primary key, so the database decides who wins a concurrent first request.
@Entity
@Table(name = "idempotency_record", indexes = @Index(name = "idx_idem_expires_at", columnList = "expiresAt"))
@Getter
@Setter
@NoArgsConstructor
public class IdempotencyRecord {

    @Id
    @Column(name = "idem_key", length = 255, nullable = false)
    private String key;

    @Column(nullable = false, length = 64)
    private String fingerprint;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private RecordStatus status;

    @Column(nullable = false)
    private Instant lockedAt;

    @Column(nullable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant expiresAt;

    private Integer responseStatus;

    @Column(length = 255)
    private String responseContentType;

    @Column(length = 1_000_000)
    private String responseBody;
}
