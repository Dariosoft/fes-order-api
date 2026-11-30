# UML 004 — order-api

## Secuencia

```mermaid
sequenceDiagram
  participant K as Kafka payments.events
  participant L as PaymentResultListener
  participant S as PaymentResultService
  participant DB as orders + outbox_messages/outbox_deliveries
  participant RK as Relay RabbitMQ
  participant K2 as Relay Kafka
  K->>L: payment.approved / payment.rejected
  L->>S: apply(event)
  S->>DB: transitionStatus(STOCK_RESERVED→PAID/CANCELLED)
  S->>DB: outbox_messages + outbox_deliveries (KAFKA/RABBIT)
  S-->>L: outcome
  L-->>K: offset
  K2->>K2: relay KAFKA publica order.paid/cancelled en orders.events
  RK->>RK: relay RABBIT publica stock.release en orders/stock.release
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
  class OutboxMessageRepository
  class OutboxDeliveryRepository
  class OutboxPublisher {
    <<interface>>
  }
  class RabbitOutboxPublisher
  class KafkaOutboxPublisher
  class OutboxRelay
  class OrderLifecycleMessageCodec
  class StockReleaseMessageCodec
  PaymentResultListener --> PaymentResultService
  PaymentResultService --> OrderRepository
  PaymentResultService --> OutboxMessageRepository
  PaymentResultService --> OutboxDeliveryRepository
  PaymentResultService --> OrderLifecycleMessageCodec
  PaymentResultService --> StockReleaseMessageCodec
  OutboxRelay --> OutboxDeliveryRepository
  OutboxRelay --> OutboxPublisher
  RabbitOutboxPublisher ..|> OutboxPublisher
  KafkaOutboxPublisher ..|> OutboxPublisher
```
