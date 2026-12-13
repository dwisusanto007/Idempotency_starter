package id.deliverai.idempotency.core;

public interface IdempotencyStore {

    AcquireResult acquire(String key, String fingerprint);

    void complete(String key, int status, String contentType, String body);

    void release(String key);

    int purgeExpired();
}
