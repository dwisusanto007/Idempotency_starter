package id.deliverai.idempotency.demo;

import java.time.Instant;

public record Order(String id, String item, int quantity, Instant createdAt) {}
