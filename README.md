# Idempotency Starter (Java 21 · Spring Boot 3.5)

Opt-in idempotency for `POST`/`PATCH`: send `Idempotency-Key: <key>`.

| Situasi | Hasil |
|---|---|
| Request pertama | Dieksekusi, respons (status + content-type + body) disimpan |
| Retry, key & payload sama | Respons pertama di-replay, handler **tidak** jalan, header `Idempotent-Replayed: true` |
| Key sama, payload beda | `422 idempotency_key_reused` |
| Key sama, request pertama masih jalan | `409` + `Retry-After: 1` |
| Respons 5xx / exception | Key dilepas, retry dieksekusi sungguhan |
| Setelah TTL (`idempotency.ttl`, default 24h) | Key dianggap baru; purge terjadwal membersihkan baris |
| Claim IN_PROGRESS > `lock-timeout` (node crash) | Diambil alih via compare-and-set |

## Desain (SOLID)
- `IdempotencyStore` (interface) diimplementasikan oleh `JpaIdempotencyStore`: filter bergantung pada abstraksi (DIP); ganti ke Redis tanpa ubah filter.
- `RequestFingerprinter` (strategy) diimplementasikan oleh `Sha256RequestFingerprinter` (OCP).
- `IdempotencyFilter` hanya orkestrasi; validasi key (`IdempotencyKeyValidator`) dan error JSON (`IdempotencyErrorWriter`) dipisah (SRP).
- `AcquireResult` sealed interface + pattern-matching `switch`: kompiler memaksa semua kasus ditangani.
- Semua dependency lewat constructor injection; konfigurasi via `@ConfigurationProperties` record; `Clock` di-inject sehingga TTL bisa dites tanpa sleep.

## Trade-off / catatan produksi
- PK = key, jadi DB yang jadi lock: benar di multi-instance, tanpa lock in-memory.
- Key bersifat global; di sistem multi-tenant, prefix key dengan user/tenant id.
- Body disimpan sebagai teks (cocok JSON). Untuk payload besar/binary pakai BLOB/object storage.
- `ddl-auto: update` hanya untuk dev; gunakan Flyway/Liquibase + Postgres di produksi.

Jalankan tes: `mvn test`
