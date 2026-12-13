package id.deliverai.idempotency.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class RequestFingerprintTest {

    @Test
    void isDeterministic() {
        assertThat(RequestFingerprint.of("POST", "/a", "x".getBytes()))
                .isEqualTo(RequestFingerprint.of("POST", "/a", "x".getBytes()))
                .hasSize(64);
    }

    @Test
    void differsOnMethodUriAndBody() {
        String base = RequestFingerprint.of("POST", "/a", "x".getBytes());
        assertThat(base).isNotEqualTo(RequestFingerprint.of("PATCH", "/a", "x".getBytes()));
        assertThat(base).isNotEqualTo(RequestFingerprint.of("POST", "/b", "x".getBytes()));
        assertThat(base).isNotEqualTo(RequestFingerprint.of("POST", "/a", "y".getBytes()));
    }

    @Test
    void fieldBoundariesAreNotAmbiguous() {
        assertThat(RequestFingerprint.of("POST", "/ab", "c".getBytes()))
                .isNotEqualTo(RequestFingerprint.of("POST", "/a", "bc".getBytes()));
    }
}
