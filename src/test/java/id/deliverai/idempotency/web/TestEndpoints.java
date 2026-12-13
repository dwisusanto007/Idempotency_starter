package id.deliverai.idempotency.web;

import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class TestEndpoints {

    public static final AtomicInteger SLOW_CALLS = new AtomicInteger();
    public static final AtomicInteger FLAKY_CALLS = new AtomicInteger();

    @PostMapping("/test/slow")
    public Map<String, Object> slow(@RequestBody Map<String, String> body) throws InterruptedException {
        int n = SLOW_CALLS.incrementAndGet();
        Thread.sleep(300);
        return Map.of("call", n, "echo", body.getOrDefault("v", ""));
    }

    @PostMapping("/test/flaky")
    public ResponseEntity<Map<String, Object>> flaky() {
        int n = FLAKY_CALLS.incrementAndGet();
        if (n == 1) {
            return ResponseEntity.status(500).body(Map.of("error", "boom"));
        }
        return ResponseEntity.ok(Map.of("call", n));
    }

    @PostMapping("/test/throws")
    public void throwsOnFirst() {
        if (FLAKY_CALLS.incrementAndGet() == 1) {
            throw new IllegalStateException("kaboom");
        }
    }
}
