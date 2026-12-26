# Order Processing System

A Spring Boot backend that takes an order from creation through payment to shipment, and stays correct when things go wrong.

## The problem

Placing an order touches stock, payment, shipping and notifications. The hard part is what happens when:

| Situation | How it is handled |
|---|---|
| Many people buy the same item at once | Stock is checked and reserved in one atomic database update |
| An order is cancelled after payment | Saga-style compensation refunds the payment, returns stock and stops the shipment |
| An order is never paid | It is cancelled after 15 minutes |
| Kafka is down | Events wait in an outbox table and are sent later |
| A message is delivered twice | The consumer recognises it and skips it |
| A message can never be processed | It goes to a dead-letter topic |
| The payment gateway is slow or failing | Timeout, retries and a circuit breaker |
| Redis is down | Requests still work, without caching or rate limiting |

## Architecture

```
REST API  ->  services  ->  PostgreSQL (orders, stock, payments, shipments, outbox)
                 |                           |
          payment gateway             outbox publisher  ->  Kafka  ->  notifications
            (simulated)
                 
Redis: caching and per-user rate limiting
```

This is a single application, not a set of microservices.

## Tech stack

Java 21, Spring Boot, Spring Data JPA, PostgreSQL, Apache Kafka, Redis, Resilience4j, Gradle, Docker Compose.

## Run it

You need Java 21, Docker and a local PostgreSQL.

```sh
createdb order_processing
docker compose up -d          # Kafka and Redis
export SPRING_DATASOURCE_USERNAME="$USER"
./gradlew bootRun             # http://localhost:8080
```

## API

| Area | Endpoints |
|---|---|
| Customers | `POST /customers`, `GET /customers/{id}` |
| Products | `POST /products`, `GET`, `PUT`, `DELETE /products/{id}` |
| Inventory | `POST /inventory`, `GET /inventory/{productId}`, `PUT /inventory/stock` |
| Orders | `POST /orders`, `GET /orders/{id}`, `POST /orders/{id}/cancel` |
| Payments | `POST /payments`, `POST /payments/{id}/confirm`, `POST /payments/{id}/fail` |
| Shipments | `POST /shipments`, then `/shipments/order/{orderId}/pack`, `ship`, `deliver` |

## Concurrency test

200 one-unit orders compete for 50 units on 32 threads (local run, not a load test):

| Stock update | Orders placed | Oversold |
|---|---|---|
| Optimistic locking, no retry | 21 to 24 | 0 |
| Atomic conditional update | 50 | 0 |

```sh
createdb order_processing_test
./gradlew test --tests '*OrderConcurrencyTest'
```

## Known limitations

- No authentication: the caller is identified by the `X-Customer-Id` header.
- The outbox publisher assumes one running instance.
- The payment gateway is called inside a database transaction.
- The payment gateway is simulated.
