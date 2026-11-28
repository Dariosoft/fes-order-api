# Plan 004 — Resultado de pago, estados del pedido y compensación

## Enfoque
Arquitectura Layered. Se agregan estados, un consumidor Kafka de `payments.events` y se generaliza
el outbox para publicar distintos tipos de evento por RabbitMQ y por Kafka.

## Estados (RF-2, RF-3, RF-8)
- `model/enums/OrderStatus` suma `PAID` y `CANCELLED`.
- `V5__extend_order_status.sql` reemplaza el check de `orders.status` para incluir los nuevos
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
- Se generalizan los relays del outbox:
  - `OutboxRelay` publica el payload crudo al exchange `orders` con routing key = `event_type`.
  - `KafkaOutboxRelay` publica el payload crudo a `orders.events` con key `aggregate_id`.
- `OrderOutbox` suma fábricas `forRabbit(...)` (status PENDING, kafka PUBLISHED) y
  `forKafka(...)` (status PUBLISHED, kafka PENDING); `order.placed` conserva ambos PENDING.
- Así `order.paid`/`order.cancelled` van solo a Kafka y `stock.release` va solo a RabbitMQ, sin
  doble escritura ni pérdida (RF-7, RF-13).

## Observabilidad y compatibilidad (RF-9, RF-14)
- `OrderEventMetrics` suma contadores de pago aplicado/ignorado/desconocido.
- Se conservan `/purchases`, `/orders`, health checks, métricas y envs.

## Pruebas
- `PaymentResultServiceTest`: aprobado, rechazado, reentrega, evento para estado no válido,
  pedido desconocido.
- `PaymentResultListenerTest` y `OrderLifecycleMessageCodecTest`.
- Relays actualizados; `./mvnw verify`.
