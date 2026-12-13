package id.deliverai.idempotency.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class IdempotencyKeyValidatorTest {

    private final IdempotencyKeyValidator validator = new IdempotencyKeyValidator();

    @ParameterizedTest
    @ValueSource(strings = {"abc", "3f2b8c1e-aaaa-bbbb-cccc-1234567890ab", "order:42_v1.0"})
    void acceptsSafeKeys(String key) {
        assertThat(validator.isValid(key)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "has space", "semi;colon"})
    void rejectsUnsafeKeys(String key) {
        assertThat(validator.isValid(key)).isFalse();
    }

    @Test
    void rejectsNullAndTooLong() {
        assertThat(validator.isValid(null)).isFalse();
        assertThat(validator.isValid("a".repeat(256))).isFalse();
        assertThat(validator.isValid("a".repeat(255))).isTrue();
    }
}
