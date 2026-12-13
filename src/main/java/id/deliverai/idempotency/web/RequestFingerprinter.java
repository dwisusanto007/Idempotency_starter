package id.deliverai.idempotency.web;

public interface RequestFingerprinter {
    String fingerprint(String method, String uriWithQuery, byte[] body);
}
