package id.deliverai.idempotency.demo;

public interface OrderService {
    Order create(OrderRequest request);
}
