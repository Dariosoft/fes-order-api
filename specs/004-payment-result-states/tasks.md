# Tasks 004 — Resultado de pago y compensación

- [ ] T1. Agregar `PAID`/`CANCELLED` y la migración `V5` (RF-2, RF-3, RF-8). Done when: `./mvnw -q test` valida el check.
- [ ] T2. Implementar `PaymentEventMessage`, reader y `PaymentResultListener` (RF-1, RF-8–RF-10). Done when: test del listener aplica e ignora según estado.
- [ ] T3. Implementar `PaymentResultService` con transición y eventos de salida (RF-2–RF-6, RF-11). Done when: aprobado/rechazado generan las filas de outbox correctas.
- [ ] T4. Generalizar `OrderOutbox` y relays para publicar payload por tipo (RF-4–RF-7, RF-12, RF-13). Done when: `order.paid`/`order.cancelled` solo van a Kafka y `stock.release` solo a RabbitMQ.
- [ ] T5. Ampliar métricas y pruebas (RF-9, RF-14). Done when: `./mvnw verify` en verde.
