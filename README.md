# Order Processing System

A Spring Boot backend that takes an order from creation through payment to shipment, and stays correct when things go wrong.

## The problem

Placing an order touches stock, payment, shipping and notifications. The hard part is what happens when something fails halfway:

| Situation | How it is handled |
|---|---|
| Two people buy the last item at once | Stock rows use optimistic locking (`@Version`); the losing request gets `409` and nothing is oversold |
| An order is cancelled after payment | Saga-style compensation: the payment is refunded, stock is returned and the shipment is stopped |
| An order is never paid | A scheduled job cancels it after 15 minutes and returns the stock |
| Kafka is down | Events wait in an outbox table and are sent later; nothing is lost |
| A message is delivered twice | The consumer recognises it and skips it |
| A message can never be processed | It goes to a dead-letter topic (`order-events.DLT`) |
| The payment gateway is slow or failing | Timeout, retries and a circuit breaker; the caller gets `503` |
| The same payment is retried | The gateway remembers the order id, so a retry cannot charge twice |
| Redis is down | Requests still work, just without caching or rate limiting |

## Architecture

```
REST API  ->  services  ->  PostgreSQL (orders, stock, payments, shipments, outbox)
                 |                           |
          payment gateway             outbox publisher  ->  Kafka  ->  notifications
        (simulated, with                (every 5s)       (order-events, DLT)
         timeout/retry/breaker)

Redis: caching (product, order, shipment, stock) and per-user rate limiting

Actuator + Micrometer  ->  Prometheus  ->  Grafana
```

This is one application, not a set of microservices. The payment gateway is simulated (`FakePaymentGateway`), so no real money moves.

## Tech stack

Java 21, Spring Boot 4, Spring Data JPA, PostgreSQL, Apache Kafka, Redis, Resilience4j, Micrometer, Prometheus, Grafana, Gradle, Docker Compose.

## Run it

You need Java 21, Docker and a local PostgreSQL on port 5432.

```sh
createdb order_processing
docker compose up -d                       # Kafka, Redis, Prometheus, Grafana
export SPRING_DATASOURCE_USERNAME="$USER"  # the default in application.yaml is not your user
./gradlew bootRun                          # http://localhost:8080
```

Tests (they need the same services running):

```sh
./gradlew test
```

## API

| Area | Endpoints |
|---|---|
| Customers | `POST /customers`, `GET /customers/{id}` |
| Products | `POST /products`, `GET`, `PUT`, `DELETE /products/{id}` |
| Inventory | `POST /inventory`, `GET /inventory/{productId}`, `GET /inventory/{productId}/in-stock`, `PUT /inventory/stock`, `/price`, `/reserve`, `/release`, `/confirm` |
| Orders | `POST /orders`, `GET /orders/{id}`, `GET /orders/customer/{customerId}`, `POST /orders/{id}/cancel` |
| Payments | `POST /payments`, `GET /payments/{id}`, `POST /payments/{id}/confirm`, `POST /payments/{id}/fail` |
| Shipments | `POST /shipments`, `GET /shipments/order/{orderId}`, then `/shipments/order/{orderId}/pack`, `ship`, `deliver`, `return` |

Callers identify themselves with the `X-Customer-Id` header (there is no login yet).

## Failure handling

**Payments.** `POST /payments` saves the payment as `PENDING` first, then calls the gateway with no database transaction open. If the gateway fails, the payment is marked `FAILED` and the caller gets `503`, so the customer can try again.

| Protection | Setting | What it does |
|---|---|---|
| Timeout | `payment-gateway.timeout: 2s` | Stops waiting for the gateway after 2 seconds |
| Retry | 3 attempts, 500 ms apart | Tries again after a failure, but not when the circuit is open |
| Circuit breaker | 50% of the last 10 calls (at least 5) | Opens for 10 s, then lets 3 test calls through |

To test it, set `payment-gateway.delay`, `fail` or `fail-first-calls` in `application.yaml`.

**Rate limiting.** Per user and per endpoint, counted in Redis. Over the limit gives `429` with a `Retry-After` header. Limits are set under `rate-limit` in `application.yaml`.

**Caching.** Cache-aside in Redis with a different time-to-live per cache. Writes clear the entry after the database commit.

## Observability

| What | Where |
|---|---|
| Health | `/actuator/health`, `/actuator/health/liveness`, `/actuator/health/readiness` (readiness depends on the database only) |
| Metrics | `/actuator/metrics`, `/actuator/prometheus` |
| Business counters | `orders_total`, `payments_total{result=success\|failed\|refunded}`, counted after the database commit |
| Circuit breaker | `resilience4j_circuitbreaker_state` |
| Request id | Every request gets an `X-Request-Id` (or keeps a valid one you send). It is printed on every log line, including the payment gateway thread. |
| Prometheus | http://localhost:9090 (reads the app every 15 s) |
| Grafana | http://localhost:3000, login `admin`; set `GRAFANA_ADMIN_PASSWORD` before the first start to change the password |

In Grafana, add a Prometheus data source with the URL `http://prometheus:9090`. Useful queries:

```
rate(orders_total[1m]) * 60                      # orders per minute
rate(payments_total[1m]) * 60                    # payments per minute, by result
sum(rate(http_server_requests_seconds_sum[1m])) / sum(rate(http_server_requests_seconds_count[1m]))   # average response time
resilience4j_circuitbreaker_state{state="open"}  # 1 when the payment circuit is open
```

SQL statements are logged; the values bound to them (names, phones, addresses) are logged only with the `dev` profile (`--spring.profiles.active=dev`).

## Known limitations

- No authentication: the caller is identified by the `X-Customer-Id` header, and the metrics pages are open.
- The outbox publisher assumes one running instance.
- If the gateway times out, the payment is saved as `FAILED` although the customer may have been charged. A reconciliation job would fix this.
- The payment gateway is simulated.
- Tests are minimal: a context-load test and a request-id filter test.
- Not containerised yet: the app runs on the host, only its dependencies run in Docker.
