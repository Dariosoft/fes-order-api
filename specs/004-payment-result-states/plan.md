# Plan 004 — Resultado de pago, estados del pedido y compensación

## Enfoque
Arquitectura Layered. Se agregan estados, un consumidor Kafka de `payments.events` y se normaliza
el outbox en mensajes canónicos y entregas por broker (RabbitMQ y Kafka).

## Estados (RF-2, RF-3, RF-8)
- `model/enums/OrderStatus` suma `PAID` y `CANCELLED`.
- `V4__extend_order_status.sql` reemplaza el check de `orders.status` para incluir los nuevos
  valores (sin editar V2).
- `OrderRepository.transitionStatus` se reutiliza: solo transiciona desde `STOCK_RESERVED`.

## Consumidor de pagos (RF-1, RF-2, RF-3, RF-8–RF-10)
- `messaging/kafka/model/PaymentEventMessage` y `reader/PaymentEventMessageReader`.
- `messaging/kafka/listener/PaymentResultListener` en `payments.events`, group
  `orders.payment-results`; decodifica, aplica y avanza offset solo si la transacción termina.
- `service/PaymentResultService` (`@Transactional`): transiciona; si aplica, carga el pedido y crea
  los eventos de salida; si no aplica, distingue desconocido/ignorado con métricas.

## Eventos de salida y Saga (RF-4–RF-7, RF-11–RF-13)
- `messaging/order/model/OrderLifecycleMessage` + `codec/OrderLifecycleMessageCodec` para
  `order.paid`/`order.cancelled`.
- `messaging/order/model/StockReleaseMessage` + `codec/StockReleaseMessageCodec` para el comando
  `stock.release`.
- El outbox se normaliza en `outbox_messages` (mensaje canónico: `message_id`, `event_type`,
  `aggregate_id`, `payload`, `occurred_at`) y `outbox_deliveries` (una fila por broker:
  `message_id`, `broker`, `status`, `attempts`, `next_attempt_at`, `published_at`).
- `OrderService` crea un mensaje `order.placed` con dos deliveries (`RABBIT` y `KAFKA`) en la misma
  transacción; `PaymentResultService` crea `order.paid`/`order.cancelled` solo con delivery `KAFKA`
  y `stock.release` solo con delivery `RABBIT`.
- `OutboxRelay` se instancia una vez por broker y publica solo las deliveries `PENDING` de su
  broker: Rabbit usa el exchange `orders` con routing key = `event_type`; Kafka usa
  `orders.events` con key `aggregate_id`.
- Así cada canal tiene su propio ciclo de reintento y desaparece el `PUBLISHED` usado como “saltar
  el otro broker” (RF-7, RF-13).

## Observabilidad y compatibilidad (RF-9, RF-14)
- `OrderEventMetrics` suma contadores de pago aplicado/ignorado/desconocido.
- `OutboxRelayMetrics` expone pendientes, publicados y fallos por broker.
- Se conservan `/purchases`, `/orders`, health checks, métricas y envs.

## Pruebas
- `PaymentResultServiceTest`: aprobado, rechazado, reentrega, evento para estado no válido,
  pedido desconocido.
- `PaymentResultListenerTest`, `OrderEventMessagesTest` y `OutboxRepositoryIntegrationTest`.
- `OutboxRelayTest`, `RabbitOutboxPublisherTest`, `KafkaOutboxPublisherTest` y
  `OutboxRelayMetricsTest`; `./mvnw verify`.
