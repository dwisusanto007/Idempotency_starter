package id.deliverai.idempotency.demo;

import java.time.Clock;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class DefaultOrderService implements OrderService {

    private final Clock clock;
    private final AtomicInteger executions = new AtomicInteger();

    @Override
    public Order create(OrderRequest req) {
        executions.incrementAndGet();
        var order = new Order(UUID.randomUUID().toString(), req.item(), req.quantity(), clock.instant());
        log.info("Created order {}", order.id());
        return order;
    }

    public int executions() {
        return executions.get();
    }

    public void resetExecutions() {
        executions.set(0);
    }
}
