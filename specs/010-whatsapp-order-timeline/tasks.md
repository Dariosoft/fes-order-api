# Tasks 010 — Pedidos por WhatsApp con timeline, permisos y edición del vendedor

## Fase A — Esquema y modelo

- [x] **T1. Crear migración `V5__whatsapp_order_timeline.sql`.** Cubre RF-7, RF-9, RF-13, RF-15, RF-22, RF-23, RF-54, RF-61.
  Done when: la migración crea `order_number_seq`, añade a `orders` `order_number` único, `buyer_account_id`, `buyer_name`, campos de entrega y `version`; añade `name` a `order_items`; crea `order_timeline` con PK `(order_id, event_type)` y checks de `event_type`/`actor_role`; reemplaza el check de estados por `PLACED/PREPARING/SHIPPED/RECEIVED` normalizando legacy a `PLACED`; Hibernate valida el esquema y no se editan V1…V4.

- [x] **T2. Actualizar entidades `Order`, `OrderItem` y crear `OrderTimeline`.** Cubre RF-7, RF-9, RF-13, RF-15, RF-22, RF-23, RF-54.
  Done when: `Order` expone los campos nuevos, `@Version` y relación con timeline; `OrderItem` incluye `name`; `OrderTimeline` mapea `order_id/event_type/occurred_at/actor_role` y existe fábrica para registrar hitos sin duplicarlos.

- [x] **T3. Ajustar enums y reglas de estado/permisos.** Cubre RF-22, RF-23, RF-24, RF-25, RF-30, RF-31, RF-50, RF-51, RF-54.
  Done when: `OrderStatus` solo contiene `PLACED/PREPARING/SHIPPED/RECEIVED`; existen `ActorRole` (`BUYER/SELLER`) y `OrderPermission`/cálculo de permisos; `Order` modela transiciones válidas y terminal `RECEIVED`; pruebas unitarias cubren permisos vacíos y por estado.

## Fase B — Sesión, clientes externos y errores HTTP

- [x] **T4. Configurar URL base y crear `AccountApiClient` de sesión.** Cubre RF-1, RF-2, RF-59, RF-60.
  Done when: `application.yaml` toma `ACCOUNT_API_BASE_URL` y `CATALOG_API_BASE_URL` desde entorno; `AccountApiClient` llama `GET /accounts/session` reenviando la cookie y decodifica `{authenticated,id,email,name}`; prueba unitaria verifica cookie, URL y falta de campos extra.

- [x] **T5. Crear `CatalogApiClient` de consulta de producto.** Cubre RF-10, RF-11, RF-59.
  Done when: el cliente llama `GET /catalog/products/{productId}?ownerAccountId={tenantId}` y decodifica `{id, ownerAccountId, name, price, currency, stock, stage}` con `stock` nullable; pruebas cubren 200 con stock, 200 con stock nulo, 404 y error de formato.

- [x] **T6. Implementar `SessionResolver` y excepciones/mapeo HTTP estándar.** Cubre RF-3, RF-4, RF-5, RF-6, RF-63.
  Done when: sesión ausente, cookie inválida o `authenticated=false` produce 401; existen `UnauthorizedSessionException`, `ForbiddenOrderAccessException`, `OrderNotFoundException` y `OrderConflictException`; `ApiExceptionHandler` mapea 401/403/404/409/400 y `ErrorResponse` incluye los nuevos códigos; pruebas web verifican cada código.

## Fase C — Alta de pedido

- [x] **T7. Crear DTOs de alta y edición de pedido.** Cubre RF-7, RF-8, RF-9, RF-17, RF-20, RF-39.
  Done when: existen `CreateOrderRequest`/`DeliveryAddressRequest`/`OrderItemRequest` con validaciones (ítems no vacíos, `productId`, cantidad entera > 0, dirección completa, notas opcionales), `EditOrderItemsRequest(items[{productId, quantity}])` y `OrderResponse` con factoría y `totalsByCurrency[{currency, total}]`; no aceptan precio ni moneda enviados por el cliente.

- [x] **T8. Implementar `OrderNumberService` con secuencia global.** Cubre RF-15.
  Done when: obtiene el siguiente valor de `order_number_seq` y lo formatea `#%06d`; prueba unitaria verifica ceros a la izquierda y unicidad delegada en secuencia/constraint.

- [x] **T9. Extender `OrderPlacedMessage` y codec con `orderNumber`.** Cubre RF-18, RF-19.
  Done when: el payload JSON de `order.placed` incluye `orderNumber` visible y `totalsByCurrency` además de `eventId`, `eventType`, `occurredAt`, `orderId`, `tenantId` e `items`; `total` y `currency` legacy solo se pueblan en pedidos de una sola moneda y quedan nulos/omitidos en pedidos multi-moneda; pruebas de codec verifican serialización/deserialización y el evento sigue con `eventType=order.placed`.

- [x] **T10. Implementar `OrderCreationService`.** Cubre RF-7, RF-9, RF-10, RF-11, RF-12, RF-13, RF-14, RF-15, RF-16, RF-18, RF-19, RF-20, RF-21.
  Done when: valida sesión y body (400), consulta catálogo por ítem, rechaza 400 producto inexistente/ajeno/sin stock, omite stock nulo, permite monedas mixtas y calcula `totalsByCurrency` HALF_UP, guarda pedido `PLACED` con `buyerAccountId` de sesión, snapshot de dirección/notas, ítems con nombre/precio/moneda, hito `PLACED`/`BUYER` y outbox `order.placed` (RABBIT+KAFKA) con `orderNumber` y `totalsByCurrency` en el payload (más `total`/`currency` legacy solo si hay una sola moneda) en una transacción; devuelve `OrderResponse` con `totalsByCurrency`.

- [x] **T11. Exponer `POST /orders/purchases` y probar el contrato nuevo.** Cubre RF-7, RF-8, RF-17, RF-20, RF-63.
  Done when: `PurchaseOrderController` responde 201 con `{orderId, orderNumber, status:"PLACED", totalsByCurrency}`, 400 con validaciones/producto/stock y 401 sin sesión; las pruebas web confirman que el contrato anterior ya no se acepta y la ruta sigue bajo `/orders`.

## Fase D — Listados, detalle compartido y permisos

- [x] **T12. Implementar `OrderQueryService` para `GET /orders/purchases` y `GET /orders/sales`.** Cubre RF-26, RF-27, RF-32, RF-60.
  Done when: cada listado filtra por `buyerAccountId` o `tenantId` de sesión, ordena `createdAt DESC`, pagina de 20 con `page` 1-based (default 1), devuelve `OrderPageResponse` con mini detalle `{orderId, orderNumber, createdAt, status, totalsByCurrency, itemCount, storeName|buyerName}`; `storeName` se resuelve desde account-api con caché por petición y `buyerName` desde el pedido; páginas inválidas responden 400 y no hay filtros.

- [x] **T13. Implementar detalle compartido, timeline y permisos.** Cubre RF-24, RF-25, RF-28, RF-29, RF-30, RF-31, RF-32.
  Done when: el detalle devuelve `viewerRole`, `permissions`, `orderNumber`, `createdAt`, `status`, `items[{productId,name,quantity,unitPrice,currency}]`, `totalsByCurrency`, `deliveryAddress`, `deliveryNotes` y `timeline[{eventType,occurredAt,actorRole}]` completo para ambos roles; comprador dueño o vendedor dueño en compras, solo vendedor en ventas; cuenta ajena 403; misma cuenta comprador/vendedor resuelve rol por contexto.

- [x] **T14. Exponer endpoints GET de compras y ventas.** Cubre RF-26, RF-27, RF-28, RF-29, RF-32, RF-63.
  Done when: `PurchaseOrderController`/`SalesOrderController` exponen `GET /orders/purchases`, `GET /orders/purchases/{orderId}`, `GET /orders/sales` y `GET /orders/sales/{orderId}` con 200/401/403/404 correctos y pruebas web de contratos y paginación.

## Fase E — Transiciones de estado

- [x] **T15. Implementar `OrderTransitionService` (aceptar, enviar, recibir).** Cubre RF-33, RF-34, RF-35, RF-36, RF-37, RF-38, RF-47, RF-48, RF-49, RF-50, RF-51, RF-52, RF-53.
  Done when: `accept` exige `PLACED` y dueño vendedor, `ship` exige `PREPARING` y dueño vendedor, `receive` exige `SHIPPED` y dueño comprador; registra hito con `actorRole` correcto, no emite eventos de dominio, responde 403/404/409/200 según corresponda, bloquea acciones de vendedor en `SHIPPED`/`RECEIVED`, y conflictos concurrentes dejan un solo hito y devuelven 409.

- [x] **T16. Exponer endpoints de transición y probarlos.** Cubre RF-33, RF-34, RF-35, RF-36, RF-37, RF-38, RF-47, RF-48, RF-49, RF-52, RF-63.
  Done when: `POST /orders/purchases/{orderId}/receive`, `POST /orders/sales/{orderId}/accept` y `POST /orders/sales/{orderId}/ship` responden 200 con detalle actualizado y 401/403/404/409 en rechazos; pruebas web cubren cada caso.

## Fase F — Edición de ítems y stock

- [x] **T17. Implementar `OrderEditService` sin comandos de stock.** Cubre RF-39, RF-40, RF-41, RF-42, RF-44, RF-45, RF-46, RF-53.
  Done when: exige dueño vendedor y estado `PREPARING`; valida lista no vacía, `productId` únicos, cantidades enteras > 0 y pertenencia al vendedor, permitiendo monedas mixtas; resuelve catálogo; conserva `unitPrice`/`currency`/`name` de existentes y toma nombre/precio/moneda vigentes de nuevos; valida stock por alta/incremento con stock configurado; recalcula `totalsByCurrency` HALF_UP; calcula deltas de stock por diferencia; rechazos 400/403/404/409 no dejan cambios ni comandos; control optimista evita doble aplicación.

- [x] **T18. Crear comandos `stock.reserve`/`stock.release` y encolarlos con la edición.** Cubre RF-42, RF-43.
  Done when: existe `StockReserveMessage` + codec y se reutiliza `StockReleaseMessage`; la edición encola en la misma transacción `stock.release` para reducciones/quitas y `stock.reserve` para altas/incrementos con forma `{commandId, orderId, occurredAt, items:[{productId, quantity}]}` y delivery `RABBIT` en exchange `orders`; pruebas verifican deltas (aumentar, reducir, quitar, agregar) y que un rechazo no emite nada.

- [x] **T19. Exponer `PUT /orders/sales/{orderId}/items` y probar.** Cubre RF-39, RF-40, RF-41, RF-42, RF-43, RF-44, RF-45, RF-46, RF-63.
  Done when: el endpoint devuelve 200 con detalle actualizado (ítems, `totalsByCurrency`, timeline, permisos) y 400/401/403/404/409 en rechazos; pruebas web y de servicio cubren precio/moneda conservados en existentes, precio/moneda vigentes en nuevos, monedas mixtas permitidas, lista vacía, producto repetido/ajeno/inexistente/sin stock y comandos por diferencia.

## Fase G — Stock, pagos y compatibilidad

- [x] **T20. Adaptar `StockResultService` y listener al timeline nuevo.** Cubre RF-54, RF-55, RF-58.
  Done when: `stock.reserved`/`stock.rejected` se confirman idempotentemente, registran log/métrica y no cambian estado ni timeline; pedido desconocido también se confirma y registra; pruebas cubren reentrega y pedido desconocido.

- [x] **T21. Retirar pagos y eventos legacy del corte.** Cubre RF-54, RF-56, RF-57.
  Done when: no existe consumo de `payments.events` ni `PaymentResultService`/`PaymentResultListener`/`PaymentEventMessage`/`OrderLifecycleMessage` y codecs asociados; no se publican `order.paid`/`order.cancelled`; métricas de pago eliminadas; ninguna referencia a estados legacy compila ni se acepta; pruebas de contexto y outbox verifican ausencia de eventos de pago.

- [x] **T22. Verificar publicación `order.placed` y comandos de stock con outbox.** Cubre RF-18, RF-19, RF-43, RF-57.
  Done when: pruebas confirman `order.placed` en RabbitMQ (exchange `orders`, routing key `order.placed` hacia `stock.reserve`/`seller.notify`) y Kafka (`orders.events` con key `orderId`) con `OrderPlacedMessage` conteniendo `orderNumber` y `totalsByCurrency` además de `eventId`, `eventType`, `occurredAt`, `orderId`, `tenantId` e `items`, con `total`/`currency` legacy solo en pedidos de una sola moneda; comandos de edición solo por Rabbit; brokers caídos no pierden eventos y los relays reintentan; no se publican eventos de dominio de `PREPARING`/`SHIPPED`/`RECEIVED`.

- [x] **T23. Revisar compatibilidad operativa y límites de servicio.** Cubre RF-8, RF-59, RF-60, RF-61, RF-62.
  Done when: `./mvnw verify` pasa con `/orders` bajo prefijo existente, Actuator/health/métricas y variables de entorno conservadas; no hay escrituras a catálogo/cuentas/direcciones/pagos ni envío de WhatsApp; `application.yaml` incluye `ACCOUNT_API_BASE_URL` y `CATALOG_API_BASE_URL` sin secretos.

## Fase H — Integración y cierre

- [x] **T24. Añadir pruebas de migración y persistencia con Testcontainers.** Cubre RF-3, RF-7, RF-9, RF-13, RF-15, RF-22, RF-23, RF-54, RF-61.
  Done when: la prueba aplica V5 sobre PostgreSQL y verifica secuencia/`orderNumber` único, columnas de pedido/ítem, `order_timeline`, constraints de estados/roles y normalización de filas legacy; Hibernate `ddl-auto=validate` pasa.

- [x] **T25. Añadir pruebas de autorización, contratos y concurrencia.** Cubre RF-1, RF-2, RF-3, RF-4, RF-5, RF-6, RF-32, RF-40, RF-44, RF-45, RF-52, RF-53, RF-63.
  Done when: suite cubre 401/403/404/409/400 en todos los endpoints, sesión con `id` compartido comprador/vendedor, paginación de 20 y concurrencia de transición/edición con un solo éxito y 409 en la otra; `./mvnw verify` en verde.

- [ ] **T26. Demo manual integral y cierre.** Cubre RF-7, RF-15, RF-17, RF-18, RF-26, RF-27, RF-33, RF-36, RF-39, RF-41, RF-42, RF-43, RF-47, RF-55, RF-56, RF-60, RF-63.
  Done when: demo crea pedido y devuelve `#xxxxxx`/`PLACED`/`totalsByCurrency`; vendedor lista ventas, acepta, edita conservando precio/moneda de existentes/tomando vigentes en nuevos y emitiendo comandos por diferencia, y envía; comprador lista compras con tienda y confirma recepción; timeline llega a `RECEIVED`; `order.placed` llega a RabbitMQ/Kafka con `orderNumber`, `totalsByCurrency` y los campos existentes en `OrderPlacedMessage` (legacy `total`/`currency` solo para pedidos de una moneda); stock results no cambian estado; no hay pagos; `./mvnw verify` en verde.
