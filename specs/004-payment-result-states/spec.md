# Spec 004 — Resultado de pago en el pedido y compensación de stock

## Contexto y objetivo

El pedido ya sabe reservar stock y quedar en `STOCK_RESERVED`, pero no conoce el resultado del
pago. La Fase 3 necesita que `order-api` consuma `payment.approved` / `payment.rejected` desde
Kafka, transicione el pedido a `PAID` o `CANCELLED`, publique esos hitos en el log de dominio y,
ante un rechazo, dispare la liberación del stock reservado como primera Saga completa.

## Usuarios / actores

- `payment-api`, productor de los eventos de pago.
- `catalog-api`, consumidor del comando de liberación.
- `notifications-api` y `analytics-api`, consumidores de los eventos de pedido.
- Cliente y vendedor, que ven el resultado final del pedido.

## Historias de usuario

- H1: Como cliente quiero que un pago aprobado deje el pedido `PAID`.
- H2: Como cliente quiero que un pago rechazado cancele el pedido y libere su stock.
- H3: Como analítica quiero recibir `order.paid` y `order.cancelled` como eventos de pedido.
- H4: Como operador quiero que reentregas y eventos fuera de orden no corrompan el pedido.

## Requisitos funcionales (criterios de aceptación en EARS)

- RF-1: EL SISTEMA consumirá los eventos del topic Kafka `payments.events` en el consumer group `orders.payment-results`.
- RF-2: CUANDO reciba `payment.approved` para un pedido en `STOCK_RESERVED`, EL SISTEMA transicionará el pedido a `PAID` conservando tenant, ítems, precios, total y moneda.
- RF-3: CUANDO reciba `payment.rejected` para un pedido en `STOCK_RESERVED`, EL SISTEMA transicionará el pedido a `CANCELLED` conservando tenant, ítems, precios, total y moneda.
- RF-4: CUANDO aplique una transición a `PAID`, EL SISTEMA almacenará y publicará en `orders.events` el evento `order.paid` con key `orderId`.
- RF-5: CUANDO aplique una transición a `CANCELLED`, EL SISTEMA almacenará y publicará en `orders.events` el evento `order.cancelled` con key `orderId`.
- RF-6: CUANDO cancele un pedido por pago rechazado, EL SISTEMA publicará al exchange `orders` con routing key `stock.release` un comando con `orderId` y los ítems del pedido.
- RF-7: SI la publicación del comando `stock.release` no se confirma, ENTONCES EL SISTEMA no avanzará el offset de Kafka y reintentará el evento.
- RF-8: SI el pedido no está en `STOCK_RESERVED`, ENTONCES EL SISTEMA ignorará el evento de pago sin cambiar el pedido.
- RF-9: SI el evento de pago corresponde a un pedido desconocido, ENTONCES EL SISTEMA confirmará la recepción, registrará el hecho y la métrica, y no actualizará ningún pedido.
- RF-10: SI el mismo evento de pago se recibe más de una vez, ENTONCES EL SISTEMA lo tratará como ya procesado y no duplicará transiciones ni eventos.
- RF-11: EL SISTEMA incluirá en `order.paid` y `order.cancelled` `eventId`, `eventType`, `occurredAt`, `orderId`, `tenantId`, `total`, `currency` y la referencia del pago o el motivo.
- RF-12: EL SISTEMA publicará `order.paid` y `order.cancelled` con garantía al menos una vez y sin pérdida si Kafka no está disponible.
- RF-13: EL SISTEMA no publicará `order.paid` ni `order.cancelled` por RabbitMQ.
- RF-14: EL SISTEMA conservará `/purchases`, `/orders`, los health checks, las métricas y las variables de entorno existentes.

## Requisitos no funcionales

- Idempotencia por `eventId` y por transición desde `STOCK_RESERVED`.
- Atomicidad entre la transición del pedido y el evento de salida.
- Sin pérdida de eventos por indisponibilidad de Kafka ni del broker.
- Orden por `orderId` en la publicación.
- Observabilidad de transiciones ignoradas, desconocidas y publicaciones fallidas.

## Casos límite

- Pago aprobado y luego rechazado para el mismo pedido: prevalece la primera transición; el resto se ignora.
- Reentrega del mismo evento: no duplica transición ni evento.
- Evento de pago para pedido `PENDING`, `STOCK_REJECTED`, `PAID` o `CANCELLED`: se ignora.
- Pedido desconocido: se confirma y se registra.
- Kafka caído al emitir `order.paid`/`order.cancelled`: el evento queda pendiente en el outbox.
- Broker caído al liberar stock: el offset de Kafka no avanza hasta publicar el comando.
- Reinicio con eventos pendientes: se reanudan.
- Comando de liberación duplicado: `catalog-api` lo absorbe de forma idempotente.

## Fuera de alcance

- Procesar pagos o intentos; pertenece a `payment-api`.
- Liberar stock directamente; pertenece a `catalog-api`.
- Notificar al vendedor y proyectar analítica; pertenecen a `notifications-api` y `analytics-api`.
- Declarar topología o topics; pertenece a `infra`.
- Reembolsos, reintentos de pago o reapertura de pedidos.
- Cambiar el contrato HTTP existente.

## Criterios de finalización

- Todos los RF con test automatizado en verde y `./mvnw verify` en verde.
- Demo: `payment.approved` deja el pedido `PAID` y emite `order.paid`; `payment.rejected` deja `CANCELLED`, emite `order.cancelled` y publica `stock.release`; reentregas y eventos fuera de orden no corrompen el estado.
- `/purchases`, `/orders`, health checks y métricas siguen respondiendo.

## Dudas abiertas

Ninguna.

## Decisiones resueltas

- Estados nuevos `PAID` y `CANCELLED`, terminales y solo desde `STOCK_RESERVED`.
- La compensación de stock se dispara con un comando `stock.release` publicado a RabbitMQ tras cancelar el pedido.
- Los hitos de pedido se publican solo por Kafka en `orders.events`.
