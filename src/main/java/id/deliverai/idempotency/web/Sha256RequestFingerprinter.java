package id.deliverai.idempotency.web;

import org.springframework.stereotype.Component;

@Component
public class Sha256RequestFingerprinter implements RequestFingerprinter {
    @Override
    public String fingerprint(String method, String uriWithQuery, byte[] body) {
        return RequestFingerprint.of(method, uriWithQuery, body);
    }
}
