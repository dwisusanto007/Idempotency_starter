package id.deliverai.idempotency.core;

public sealed interface AcquireResult {

    record Acquired() implements AcquireResult {}

    record Replay(int status, String contentType, String body) implements AcquireResult {}

    record Mismatch() implements AcquireResult {}

    record InProgress() implements AcquireResult {}
}
