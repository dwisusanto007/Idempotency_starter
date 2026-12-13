package id.deliverai.idempotency.web;

import id.deliverai.idempotency.core.AcquireResult;
import id.deliverai.idempotency.core.IdempotencyProperties;
import id.deliverai.idempotency.core.IdempotencyStore;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;

@Slf4j
@Component
@RequiredArgsConstructor
public class IdempotencyFilter extends OncePerRequestFilter {

    public static final String REPLAYED_HEADER = "Idempotent-Replayed";

    private final IdempotencyStore store;
    private final IdempotencyProperties props;
    private final RequestFingerprinter fingerprinter;
    private final IdempotencyKeyValidator keyValidator;
    private final IdempotencyErrorWriter errors;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !props.methods().contains(request.getMethod().toUpperCase())
                || request.getHeader(props.headerName()) == null;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String key = request.getHeader(props.headerName()).trim();
        if (!keyValidator.isValid(key)) {
            errors.write(response, HttpStatus.BAD_REQUEST, "invalid_idempotency_key",
                    "Idempotency key must be 1-255 chars of [A-Za-z0-9_-.:]");
            return;
        }

        var cached = new CachedBodyRequest(request);
        String uri = request.getRequestURI() + (request.getQueryString() == null ? "" : "?" + request.getQueryString());
        String fingerprint = fingerprinter.fingerprint(request.getMethod(), uri, cached.body());

        switch (store.acquire(key, fingerprint)) {
            case AcquireResult.Replay r -> replay(response, r);
            case AcquireResult.Mismatch ignored -> errors.write(response, HttpStatus.UNPROCESSABLE_ENTITY,
                    "idempotency_key_reused", "Idempotency key was already used with a different request");
            case AcquireResult.InProgress ignored -> {
                response.setHeader("Retry-After", "1");
                errors.write(response, HttpStatus.CONFLICT, "request_in_progress",
                        "A request with this idempotency key is still being processed");
            }
            case AcquireResult.Acquired ignored -> execute(key, cached, response, chain);
        }
    }

    private void execute(String key, CachedBodyRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        var wrapper = new ContentCachingResponseWrapper(response);
        try {
            chain.doFilter(request, wrapper);
        } catch (IOException | ServletException | RuntimeException e) {
            store.release(key);
            throw e;
        }

        int status = wrapper.getStatus();
        if (status >= 500) {
            store.release(key);
        } else {
            store.complete(key, status, wrapper.getContentType(),
                    new String(wrapper.getContentAsByteArray(), StandardCharsets.UTF_8));
        }
        wrapper.copyBodyToResponse();
    }

    private void replay(HttpServletResponse response, AcquireResult.Replay r) throws IOException {
        response.setStatus(r.status());
        response.setHeader(REPLAYED_HEADER, "true");
        if (r.contentType() != null) {
            response.setContentType(r.contentType());
        }
        if (r.body() != null && !r.body().isEmpty()) {
            response.getOutputStream().write(r.body().getBytes(StandardCharsets.UTF_8));
        }
    }
}
