package id.deliverai.idempotency.demo;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

public record OrderRequest(@NotBlank String item, @Min(1) int quantity) {}
