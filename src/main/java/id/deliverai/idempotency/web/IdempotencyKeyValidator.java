package id.deliverai.idempotency.web;

import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
public class IdempotencyKeyValidator {
    private static final Pattern VALID = Pattern.compile("[A-Za-z0-9_\\-.:]{1,255}");

    public boolean isValid(String key) {
        return key != null && VALID.matcher(key).matches();
    }
}
