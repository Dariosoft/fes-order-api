# UML 004 — order-api

## Secuencia

```mermaid
sequenceDiagram
  participant K as Kafka payments.events
  participant L as PaymentResultListener
  participant S as PaymentResultService
  participant DB as orders + order_outbox
  participant RK as Relay RabbitMQ
  participant K2 as Relay Kafka
  K->>L: payment.approved / payment.rejected
  L->>S: apply(event)
  S->>DB: transitionStatus(STOCK_RESERVED→PAID/CANCELLED)
  S->>DB: outbox order.paid/cancelled (Kafka) y stock.release (Rabbit)
  S-->>L: outcome
  L-->>K: offset
  K2->>K2: publica order.paid/cancelled en orders.events
  RK->>RK: publica stock.release en orders/stock.release
```

## Estados

```mermaid
stateDiagram-v2
  [*] --> PENDING
  PENDING --> STOCK_RESERVED: stock.reserved
  PENDING --> STOCK_REJECTED: stock.rejected
  STOCK_RESERVED --> PAID: payment.approved
  STOCK_RESERVED --> CANCELLED: payment.rejected
  PAID --> [*]
  CANCELLED --> [*]
```

## Estructura

```mermaid
classDiagram
  class PaymentResultListener
  class PaymentResultService
  class OrderRepository
  class OrderOutboxRepository
  class OutboxRelay
  class KafkaOutboxRelay
  class OrderLifecycleMessageCodec
  class StockReleaseMessageCodec
  PaymentResultListener --> PaymentResultService
  PaymentResultService --> OrderRepository
  PaymentResultService --> OrderOutboxRepository
  PaymentResultService --> OrderLifecycleMessageCodec
  PaymentResultService --> StockReleaseMessageCodec
  OutboxRelay --> OrderOutboxRepository
  KafkaOutboxRelay --> OrderOutboxRepository
```
