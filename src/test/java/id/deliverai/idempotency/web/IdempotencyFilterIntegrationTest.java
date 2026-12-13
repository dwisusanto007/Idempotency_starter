package id.deliverai.idempotency.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import id.deliverai.idempotency.MutableClock;
import id.deliverai.idempotency.TestSupportConfig;
import id.deliverai.idempotency.core.IdempotencyRecord;
import id.deliverai.idempotency.core.IdempotencyRepository;
import id.deliverai.idempotency.core.IdempotencyStore;
import id.deliverai.idempotency.core.RecordStatus;
import id.deliverai.idempotency.demo.DefaultOrderService;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestSupportConfig.class)
class IdempotencyFilterIntegrationTest {

    private static final String H = "Idempotency-Key";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired DefaultOrderService orders;
    @Autowired IdempotencyRepository repository;
    @Autowired IdempotencyStore store;
    @Autowired MutableClock clock;
    @Autowired RequestFingerprinter fingerprinter;

    @BeforeEach
    void reset() {
        repository.deleteAll();
        orders.resetExecutions();
        clock.reset();
        TestEndpoints.SLOW_CALLS.set(0);
        TestEndpoints.FLAKY_CALLS.set(0);
    }

    private MockHttpServletResponse postOrder(String key, String json) throws Exception {
        var req = post("/api/orders").contentType(MediaType.APPLICATION_JSON).content(json);
        if (key != null) req.header(H, key);
        return mvc.perform(req).andReturn().getResponse();
    }

    private static final String BODY = "{\"item\":\"book\",\"quantity\":2}";

    @Test
    void secondCallReturnsTheFirstResult_andHandlerRunsOnce() throws Exception {
        var first = postOrder("key-1", BODY);
        var second = postOrder("key-1", BODY);

        assertThat(first.getStatus()).isEqualTo(201);
        assertThat(first.getHeader(IdempotencyFilter.REPLAYED_HEADER)).isNull();

        assertThat(second.getStatus()).isEqualTo(201);
        assertThat(second.getHeader(IdempotencyFilter.REPLAYED_HEADER)).isEqualTo("true");
        assertThat(second.getContentAsString()).isEqualTo(first.getContentAsString());
        assertThat(second.getContentType()).isEqualTo(first.getContentType());
        assertThat(orders.executions()).isEqualTo(1);
    }

    @Test
    void differentKeysAreIndependent() throws Exception {
        var a = postOrder("key-a", BODY);
        var b = postOrder("key-b", BODY);

        assertThat(a.getContentAsString()).isNotEqualTo(b.getContentAsString());
        assertThat(orders.executions()).isEqualTo(2);
    }

    @Test
    void requestWithoutHeaderIsNotDeduplicated() throws Exception {
        postOrder(null, BODY);
        postOrder(null, BODY);
        assertThat(orders.executions()).isEqualTo(2);
        assertThat(repository.count()).isZero();
    }

    @Test
    void sameKeyWithDifferentPayloadIsRejected() throws Exception {
        postOrder("key-1", BODY);
        var res = postOrder("key-1", "{\"item\":\"pen\",\"quantity\":9}");

        assertThat(res.getStatus()).isEqualTo(422);
        assertThat(res.getContentAsString()).contains("idempotency_key_reused");
        assertThat(orders.executions()).isEqualTo(1);
    }

    @Test
    void invalidKeyIsRejected() throws Exception {
        assertThat(postOrder("bad key with spaces!", BODY).getStatus()).isEqualTo(400);
        assertThat(orders.executions()).isZero();
    }

    @Test
    void clientErrorsAreReplayedToo() throws Exception {
        var first = postOrder("key-bad", "{\"item\":\"\",\"quantity\":0}");
        var second = postOrder("key-bad", "{\"item\":\"\",\"quantity\":0}");

        assertThat(first.getStatus()).isEqualTo(400);
        assertThat(second.getStatus()).isEqualTo(400);
        assertThat(second.getHeader(IdempotencyFilter.REPLAYED_HEADER)).isEqualTo("true");
    }

    @Test
    void serverErrorIsNotCached_soRetryExecutesAgain() throws Exception {
        var first = mvc.perform(post("/test/flaky").header(H, "k5").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andReturn().getResponse();
        var retry = mvc.perform(post("/test/flaky").header(H, "k5").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andReturn().getResponse();
        var replay = mvc.perform(post("/test/flaky").header(H, "k5").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andReturn().getResponse();

        assertThat(first.getStatus()).isEqualTo(500);
        assertThat(retry.getStatus()).isEqualTo(200);
        assertThat(retry.getHeader(IdempotencyFilter.REPLAYED_HEADER)).isNull();
        assertThat(replay.getContentAsString()).isEqualTo(retry.getContentAsString());
        assertThat(TestEndpoints.FLAKY_CALLS.get()).isEqualTo(2);
    }

    @Test
    void thrownExceptionReleasesTheKey() throws Exception {
        try {
            mvc.perform(post("/test/throws").header(H, "k6").contentType(MediaType.APPLICATION_JSON).content("{}"));
        } catch (Exception expected) {
        }
        assertThat(repository.findById("k6")).isEmpty();
        mvc.perform(post("/test/throws").header(H, "k6").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk());
    }

    @Test
    void responseIsNoLongerReplayedAfterTtl() throws Exception {
        var first = postOrder("key-ttl", BODY);

        clock.advance(Duration.ofHours(23));
        assertThat(postOrder("key-ttl", BODY).getContentAsString()).isEqualTo(first.getContentAsString());

        clock.advance(Duration.ofHours(2));
        var afterExpiry = postOrder("key-ttl", BODY);

        assertThat(afterExpiry.getHeader(IdempotencyFilter.REPLAYED_HEADER)).isNull();
        assertThat(afterExpiry.getContentAsString()).isNotEqualTo(first.getContentAsString());
        assertThat(orders.executions()).isEqualTo(2);
    }

    @Test
    void purgeRemovesOnlyExpiredRecords() throws Exception {
        postOrder("old", BODY);
        clock.advance(Duration.ofHours(25));
        postOrder("fresh", BODY);

        assertThat(store.purgeExpired()).isEqualTo(1);
        assertThat(repository.findById("old")).isEmpty();
        assertThat(repository.findById("fresh")).isPresent();
    }

    @Test
    void concurrentSameKeyRequests_executeOnce_andAllGetTheSameResult() throws Exception {
        int threads = 8;
        var pool = Executors.newFixedThreadPool(threads);
        try {
            List<Future<JsonNode>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                Callable<JsonNode> task = () -> {
                    for (int attempt = 0; attempt < 50; attempt++) {
                        var res = mvc.perform(post("/test/slow").header(H, "race")
                                .contentType(MediaType.APPLICATION_JSON).content("{\"v\":\"x\"}")).andReturn().getResponse();
                        if (res.getStatus() == 200) return mapper.readTree(res.getContentAsString());
                        assertThat(res.getStatus()).isEqualTo(409);
                        Thread.sleep(50);
                    }
                    throw new AssertionError("never got a 200");
                };
                futures.add(pool.submit(task));
            }
            JsonNode expected = futures.get(0).get();
            for (var f : futures) assertThat(f.get()).isEqualTo(expected);
        } finally {
            pool.shutdownNow();
        }
        assertThat(TestEndpoints.SLOW_CALLS.get()).isEqualTo(1);
    }

    @Test
    void requestWhileFirstIsInFlightGets409() throws Exception {
        var inFlight = new IdempotencyRecord();
        inFlight.setKey("busy");
        inFlight.setFingerprint(fingerprinter.fingerprint("POST", "/api/orders", BODY.getBytes()));
        inFlight.setStatus(RecordStatus.IN_PROGRESS);
        inFlight.setCreatedAt(clock.instant());
        inFlight.setLockedAt(clock.instant());
        inFlight.setExpiresAt(clock.instant().plus(Duration.ofHours(24)));
        repository.save(inFlight);

        var res = postOrder("busy", BODY);

        assertThat(res.getStatus()).isEqualTo(409);
        assertThat(res.getHeader("Retry-After")).isEqualTo("1");
        assertThat(orders.executions()).isZero();

        clock.advance(Duration.ofSeconds(61));
        var takeover = postOrder("busy", BODY);
        assertThat(takeover.getStatus()).isEqualTo(201);
        assertThat(orders.executions()).isEqualTo(1);
    }
}
