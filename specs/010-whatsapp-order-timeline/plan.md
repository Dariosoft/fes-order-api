# Plan 010 — Pedidos por WhatsApp con timeline, permisos y edición del vendedor

## 1. Resumen

Implementar en `order-api` (arquitectura Layered, paquete `com.friendlyeshop.order`) el nuevo flujo de pedidos iniciados por WhatsApp con estados `PLACED` → `PREPARING` → `SHIPPED` → `RECEIVED`, timeline interno, detalle compartido con permisos por rol, listados paginados de compras y ventas, acciones de aceptar/editar/enviar/recibir, ajuste de stock por diferencia y totales por moneda (`totalsByCurrency`) para pedidos que pueden mezclar monedas. El flujo reemplaza por completo al legacy (`PENDING`, `STOCK_RESERVED`, `STOCK_REJECTED`, `PAID`, `CANCELLED`), retira el procesamiento de pagos de este corte y reutiliza el outbox, RabbitMQ (exchange `orders`) y Kafka (`orders.events`) existentes. Las sesiones y productos se resuelven contra `fes-account-api` y `fes-catalog-api` por HTTP. Cubre RF-1 … RF-63.

## 2. Configuración e integraciones externas

- `application.yaml`: añadir las URL base desde entorno, conservando las variables existentes:
  - `app.account-api.base-url: ${ACCOUNT_API_BASE_URL:http://localhost:8081}`
  - `app.catalog-api.base-url: ${CATALOG_API_BASE_URL:http://localhost:8082}`
- No se añaden dependencias nuevas: se usa `RestClient` de Spring Web para HTTP y la mensajería ya presente (Spring AMQP, Spring Kafka).
- `client/account/AccountApiClient`:
  - `GET {ACCOUNT_API_BASE_URL}/accounts/session` reenviando la cookie de la solicitud entrante; decodifica `SessionDetails(authenticated, id, email, name)` (RF-1, RF-2).
  - `GET {account}/accounts/shops/by-account/{sellerAccountId}` (endpoint público existente) para resolver el nombre de tienda en el listado de compras (RF-26).
- `client/catalog/CatalogApiClient`:
  - `GET {CATALOG_API_BASE_URL}/catalog/products/{productId}?ownerAccountId={tenantId}`; decodifica `ProductDetails(id, ownerAccountId, name, price, currency, stock, stage)` con `stock` nullable (RF-10, RF-11).
- `auth/session/SessionResolver`: obtiene la cookie de la solicitud, llama a `AccountApiClient.session(...)`, exige `authenticated=true` y expone `id` como `accountId` comprador/vendedor; cualquier ausencia de sesión, cookie inválida o `authenticated=false` se traduce en 401 (RF-1, RF-2, RF-3, RF-5).
- Cookies: se reenvía el header `Cookie` tal cual llega; no se crean cookies nuevas en `order-api`.

## 3. Esquema y migración

Nueva migración Flyway `V5__whatsapp_order_timeline.sql` (no se editan V1…V4):

- Secuencia global `order_number_seq START 1`.
- `orders`:
  - `order_number BIGINT NOT NULL UNIQUE` (visible como `#%06d`, generado con `nextval('order_number_seq')`) (RF-15).
  - `buyer_account_id UUID NOT NULL` y `buyer_name VARCHAR(120)` (nombre de comprador desde la sesión al crear) (RF-7, RF-27).
  - Instantánea de entrega: `delivery_street`, `delivery_number`, `delivery_locality`, `delivery_postal_code`, `delivery_province`, `delivery_notes` (RF-9).
  - `version BIGINT NOT NULL DEFAULT 0` para control optimista y conflictos concurrentes (RF-53).
  - Reemplazo de `orders_status_check` por `('PLACED','PREPARING','SHIPPED','RECEIVED')`; antes de aplicar el nuevo check, las filas legacy existentes se normalizan a `PLACED` para no dejar estados fuera del nuevo timeline (RF-54).
  - Índices `(buyer_account_id, created_at DESC)` y `(tenant_id, created_at DESC)` para los listados (RF-26, RF-27).
- `order_items`: añadir `name VARCHAR(200) NOT NULL` (con backfill para filas existentes) para conservar el nombre acordado (RF-13).
- Nueva tabla `order_timeline`:
  - `order_id UUID NOT NULL REFERENCES orders(id) ON DELETE CASCADE`
  - `event_type VARCHAR(20) NOT NULL CHECK (event_type IN ('PLACED','PREPARING','SHIPPED','RECEIVED'))`
  - `occurred_at TIMESTAMPTZ NOT NULL`
  - `actor_role VARCHAR(10) NOT NULL CHECK (actor_role IN ('BUYER','SELLER'))`
  - PK `(order_id, event_type)` para impedir hitos duplicados (RF-22, RF-23, RF-52, RF-53).
- No se escriben tablas de catálogo, cuentas, direcciones ni pagos (RF-61).

## 4. Modelo, estados y timeline (RF-22, RF-23, RF-30, RF-50…RF-57)

- `model/enums/OrderStatus`: queda con `PLACED`, `PREPARING`, `SHIPPED`, `RECEIVED`; se eliminan los valores legacy (RF-54).
- `model/enums/ActorRole`: `BUYER`, `SELLER`.
- `model/enums/OrderAction` (o lista de strings controlada): `ACCEPT`, `EDIT`, `SHIP`, `RECEIVE`.
- `model/Order`: suma `orderNumber`, `buyerAccountId`, `buyerName`, campos de dirección/observaciones, `version` (`@Version`) y relación `@OneToMany` con `OrderTimeline`. Métodos explícitos de transición con precondición de estado (`accept()`, `ship()`, `receive()`) y de registro de hito; `PLACED` se registra al crear (RF-16).
- `model/OrderItem`: suma `name`; conserva `unitPrice` y `currency` acordados (RF-13, RF-41).
- Totales por moneda: el pedido no tiene un `total`/`currency` único en sus respuestas; `OrderTotalCalculator` agrupa los ítems por moneda y produce `totalsByCurrency: [{currency, total}]` con HALF_UP a 2 decimales. No se divide ni bloquea un pedido con monedas mixtas (RF-14).
- `model/OrderTimeline`: entidad con `order_id`, `event_type`, `occurred_at`, `actor_role`.
- `model/enums/OrderPermission`: cálculo de permisos por `viewerRole` y estado (RF-30):
  - Vendedor: `ACCEPT` en `PLACED`; `EDIT` y `SHIP` en `PREPARING`; vacío en `SHIPPED`/`RECEIVED`.
  - Comprador: `RECEIVE` en `SHIPPED`; vacío en el resto.
- Los estados sensibles se protegen con `@Version` y transición condicional; los conflictos de concurrencia se traducen en 409 (RF-53).

## 5. Contratos HTTP, controladores y DTOs

Los controladores viven en `controller/` (el prefijo `/orders` lo siguen poniendo `ApiPathConfig`), son delgados y delegan en `service/`. DTOs en `model/dto/request`, `model/dto/in` y `model/dto/out`, con factorías `from(...)` en los `*Details`/`*Response` cuando corresponda.

### 5.1 Controlador de compras (`@RequestMapping("/purchases")`)

| Método y ruta | Request | Response | RF |
|---|---|---|---|
| `POST /orders/purchases` | `CreateOrderRequest(tenantId, items[{productId, quantity}], deliveryAddress{street, number, locality, postalCode, province}, deliveryNotes?)` | 201 `OrderResponse(orderId, orderNumber, status=PLACED, totalsByCurrency)` | RF-7, RF-8, RF-17 |
| `GET /orders/purchases?page=` | `page` 1-based opcional (default 1), tamaño fijo 20, sin filtros | 200 `OrderPageResponse(items[], page, size=20, totalItems, totalPages)` con `OrderSummaryResponse(orderId, orderNumber, createdAt, status, totalsByCurrency, itemCount, storeName)` | RF-26 |
| `GET /orders/purchases/{orderId}` | — | 200 `OrderDetailResponse` compartido | RF-28 |
| `POST /orders/purchases/{orderId}/receive` | — | 200 `OrderDetailResponse` actualizado | RF-33 |

### 5.2 Controlador de ventas (`@RequestMapping("/sales")`)

| Método y ruta | Request | Response | RF |
|---|---|---|---|
| `GET /orders/sales?page=` | `page` 1-based opcional (default 1), tamaño fijo 20, sin filtros | 200 `OrderPageResponse` con `OrderSummaryResponse(..., totalsByCurrency, buyerName)` | RF-27 |
| `GET /orders/sales/{orderId}` | — | 200 `OrderDetailResponse` con `viewerRole=SELLER` | RF-29 |
| `POST /orders/sales/{orderId}/accept` | — | 200 `OrderDetailResponse` actualizado | RF-36 |
| `PUT /orders/sales/{orderId}/items` | `EditOrderItemsRequest(items[{productId, quantity}])` | 200 `OrderDetailResponse` actualizado | RF-39 |
| `POST /orders/sales/{orderId}/ship` | — | 200 `OrderDetailResponse` actualizado | RF-47 |

### 5.3 Forma del detalle compartido (RF-28, RF-29, RF-30)

`OrderDetailResponse`:
- `viewerRole`: `BUYER` o `SELLER`.
- `permissions`: `string[]` con subconjunto de `ACCEPT`, `EDIT`, `SHIP`, `RECEIVE`.
- `orderNumber` (`#xxxxxx`), `createdAt`, `status`, `totalsByCurrency` (`[{currency, total}]`).
- `items`: `[{productId, name, quantity, unitPrice, currency}]`.
- `deliveryAddress`: `{street, number, locality, postalCode, province}` y `deliveryNotes`.
- `timeline`: `[{eventType, occurredAt, actorRole}]`, siempre completo para ambos roles, ordenado por avance del timeline.
- Si la misma cuenta es compradora y vendedora, el contexto de compras devuelve `BUYER` y el de ventas `SELLER` (RF-31).

### 5.4 Errores HTTP (RF-63)

- `ErrorResponse` se mantiene `{code, message, fields}` y se añaden códigos/factorías para `unauthorized`, `forbidden`, `order_not_found` y `order_conflict`.
- `ApiExceptionHandler` mapea:
  - 401: sesión ausente/inválida (`UnauthorizedSessionException`).
  - 403: rol ajeno o cuenta no dueña (`ForbiddenOrderAccessException`).
  - 404: pedido inexistente (`OrderNotFoundException`).
  - 409: estado inválido, transición no permitida o conflicto concurrente (`OrderConflictException`, `OptimisticLockingFailureException`).
  - 400: validación de body, dirección, cantidades, producto o stock (`MethodArgumentNotValidException`, `InvalidOrderException`, errores de cliente).
- Un pedido ajeno responde 403 y un pedido inexistente 404, sin revelar datos en el 403.

## 6. Servicios y casos de uso

### 6.1 Alta de pedido (RF-7…RF-21)

1. Resolver sesión (401 si falta).
2. Validar body local: `tenantId`, al menos un ítem, `productId`, cantidad entera > 0, sin productos repetidos, dirección completa; `deliveryNotes` opcional (400).
3. Consultar `CatalogApiClient` por cada `productId` con `ownerAccountId=tenantId`; rechazar 400 si no existe, no pertenece al vendedor, falla la consulta o el stock configurado es insuficiente; ignorar validación de stock si `stock` es nulo (RF-10…RF-12).
4. Calcular `totalsByCurrency` agrupando los ítems por moneda con `OrderTotalCalculator` y HALF_UP a 2 decimales; se permiten monedas mixtas sin dividir ni bloquear el pedido (RF-14).
5. Obtener `orderNumber` de `order_number_seq` y formatearlo `#%06d` (RF-15).
6. Crear `Order` en `PLACED` con `buyerAccountId=session.id`, `buyerName=session.name`, instantánea de dirección/observaciones, ítems con nombre/precio/moneda resueltos y hito `PLACED` con `actorRole=BUYER` (RF-7, RF-9, RF-13, RF-16).
7. En la misma transacción guardar pedido y encolar en outbox el `order.placed` con deliveries `RABBIT` y `KAFKA`; el payload `OrderPlacedMessage` incluye `orderNumber` y `totalsByCurrency` además de `eventId`, `eventType`, `occurredAt`, `orderId`, `tenantId` e `items`; `total` y `currency` legacy solo se pueblan si el pedido tiene una única moneda y quedan nulos/omitidos si es multi-moneda (RF-18, RF-19).
8. Devolver 201 con `orderId`, `orderNumber`, `status` y `totalsByCurrency` (RF-17).

### 6.2 Consultas de compras y ventas (RF-26…RF-32)

- `OrderQueryService`:
  - `GET /orders/purchases`: filtra por `buyer_account_id=session.id`, ordena `created_at DESC` y pagina 20; el nombre de tienda se resuelve con `AccountApiClient` por `tenantId` distinto y caché de la petición; `itemCount` desde la cantidad de ítems del pedido (RF-26).
  - `GET /orders/sales`: filtra por `tenant_id=session.id`, orden `created_at DESC`, página de 20 y usa `buyer_name` persistido (RF-27).
  - Detalle de compras: permite al comprador dueño o al vendedor dueño; califica `viewerRole` y `permissions`; devuelve `totalsByCurrency` y timeline completo (RF-28, RF-30, RF-31).
  - Detalle de ventas: solo vendedor dueño, `viewerRole=SELLER` (RF-29).
  - Cualquier otra cuenta responde 403 (RF-32).
- La consulta de detalle no modifica el pedido y no emite eventos.

### 6.3 Transiciones de estado (RF-33…RF-38, RF-47…RF-53)

- `OrderTransitionService` con métodos `accept`, `ship`, `receive`:
  - Verifica sesión -> 401; carga pedido -> 404 si no existe; valida dueño/rol -> 403; valida estado de origen -> 409.
  - Aplica la transición con bloqueo optimista/condicional y registra el nuevo hito en `order_timeline` (`PREPARING`/`SHIPPED` con `SELLER`; `RECEIVED` con `BUYER`) en la misma transacción (RF-33, RF-36, RF-47).
  - No publica eventos de dominio nuevos (RF-57).
  - Si dos solicitudes compiten, solo una actualiza y la otra recibe 409 sin duplicar hitos (RF-53).
  - `SHIPPED`/`RECEIVED` bloquean acciones del vendedor y `RECEIVED` es terminal (RF-50, RF-51).
  - Devuelve el detalle actualizado con 200.

### 6.4 Edición de ítems por el vendedor (RF-39…RF-46)

`OrderEditService`:
1. Sesión -> 401; pedido existe -> 404; dueño `tenantId == session.id` -> 403; estado `PREPARING` -> 409.
2. Validar body: al menos 1 ítem, `productId` únicos, cantidad entera > 0 (400).
3. Cargar ítems actuales del pedido en un mapa por `productId`.
4. Consultar `CatalogApiClient` para cada producto del nuevo listado; validar existencia y pertenencia al `tenantId` del pedido (400); se permiten ítems de distintas monedas. Para ítems existentes no se toma el precio/currency del catálogo: se conservan su `unitPrice`, `currency` y `name` acordados; para ítems nuevos se toman `name`, `price` y `currency` vigentes del catálogo (RF-40, RF-41).
5. Calcular deltas de stock por diferencia (RF-42):
   - Producto nuevo: reservar cantidad completa.
   - Producto existente con cantidad mayor: reservar `nueva - anterior`.
   - Producto existente con cantidad menor: liberar `anterior - nueva`.
   - Producto existente quitado: liberar `anterior` completa.
   - Producto sin cambio: sin comando.
6. Para altas/incrementos, si el producto tiene stock configurado y el stock es menor que la cantidad/diferencia requerida, responder 400 sin efectos (RF-44).
7. Reemplazar los ítems del pedido, recalcular `totalsByCurrency` con HALF_UP a 2 decimales y guardar con control optimista; si falla la validación o la persistencia no se modifican ítems ni totales (RF-39, RF-44).
8. En la misma transacción encolar los comandos de stock en el outbox con delivery `RABBIT` (RF-43):
   - `stock.release` en exchange `orders` con routing key `stock.release` y payload `{commandId, orderId, occurredAt, items:[{productId, quantity}]}` con las diferencias/ítems quitados.
   - `stock.reserve` en exchange `orders` con routing key `stock.reserve` y payload análogo con las diferencias/altas completas.
9. Devolver 200 con el detalle actualizado. Los conflictos concurrentes responden 409 sin duplicar comandos de stock (RF-53).

### 6.5 Eventos, stock y retiro de pagos (RF-18, RF-43, RF-54…RF-58)

- `OrderPlacedMessage` suma `orderNumber` y `totalsByCurrency` a los campos existentes `eventId`, `eventType`, `occurredAt`, `orderId`, `tenantId` e `items`; los campos legacy `total` y `currency` solo se pueblan cuando el pedido tiene una única moneda y quedan nulos/omitidos cuando es multi-moneda; `OrderPlacedMessageCodec` conserva la serialización JSON; el outbox publica `order.placed` en RabbitMQ (exchange `orders`, routing key `order.placed`, que los bindings existentes entregan a `stock.reserve` y `seller.notify`) y en Kafka (`orders.events`), ambos con `orderNumber` y `totalsByCurrency` (RF-18, RF-19).
- Nuevo comando `StockReserveMessage` + `StockReserveMessageCodec` y reutilización de `StockReleaseMessage`/codec para las ediciones; ambos usan el outbox existente con delivery `RABBIT` y reintentos actuales (RF-43).
- `StockResultService` se adapta al timeline nuevo: al recibir `stock.reserved`/`stock.rejected` confirma el mensaje, registra log y métrica y no cambia estado ni timeline; pedido desconocido también se confirma y registra (RF-55, RF-58).
- Se retira del corte el procesamiento de pagos: se eliminan/retiran `PaymentResultListener`, `PaymentResultService`, los DTOs/readers de `payments.events`, `OrderLifecycleMessage` y sus codecs, las métricas de pagos y la publicación de `order.paid`/`order.cancelled`; no se consumen eventos de pago (RF-56).
- Se conserva la topología y los relays de outbox sin declarar exchanges, colas ni topics nuevos (pertenecen a `infra`).

## 7. Repositorios, consultas y concurrencia

- `repository/OrderRepository`: búsquedas por `id`, `id + buyerAccountId`, `id + tenantId`, páginas por comprador/vendedor con `Pageable` y orden `createdAt DESC`, consulta nativa `nextval('order_number_seq')`, transición condicional y carga con bloqueo/versión para escrituras.
- `repository/OrderTimelineRepository`: acceso al timeline por pedido; la PK `(order_id, event_type)` evita hitos duplicados.
- `Order` con `@Version` y transacciones `@Transactional` en servicios de escritura; la traducción de conflictos a 409 se centraliza en el servicio/`ApiExceptionHandler`.
- Consultas paginadas con `PageRequest.of(page - 1, 20, Sort.by(DESC, "createdAt"))`; `page` menor a 1 o no numérico se rechaza con 400.

## 8. Archivos y capas previstas (`order-api`)

- `controller/`: `PurchaseOrderController` (`/purchases`), `SalesOrderController` (`/sales`).
- `service/`: `OrderCreationService`, `OrderQueryService`, `OrderTransitionService`, `OrderEditService`, `OrderNumberService`, `OrderPermissionService` (o reglas en `Order`), `StockResultService` adaptado, `OrderTotalCalculator` reutilizado.
- `model/`: `Order`, `OrderItem`, `OrderTimeline`; `model/enums/`: `OrderStatus`, `ActorRole`, `OrderPermission`, `Currency`.
- `model/dto/request/`: `CreateOrderRequest`, `DeliveryAddressRequest`, `OrderItemRequest`, `EditOrderItemsRequest`.
- `model/dto/in/`: `SessionDetails`, `ProductDetails`, `CreateOrderDetails`, `EditOrderItemsDetails`, `StockResultDetails`.
- `model/dto/out/`: `OrderResponse`, `OrderDetailResponse`, `OrderSummaryResponse`, `OrderPageResponse`, `OrderItemResponse`, `CurrencyTotalResponse`, `TimelineEntryResponse`, `DeliveryAddressResponse`, `ErrorResponse`.
- `client/account/AccountApiClient`, `client/catalog/CatalogApiClient`; `auth/session/SessionResolver`.
- `repository/OrderRepository`, `repository/OrderTimelineRepository`.
- `exception/`: `UnauthorizedSessionException`, `ForbiddenOrderAccessException`, `OrderNotFoundException`, `OrderConflictException`; `ApiExceptionHandler` actualizado.
- `messaging/order/model/dto/`: `StockReserveMessage`, `StockReserveItem`; `messaging/order/codec/StockReserveMessageCodec`; actualización de `OrderPlacedMessage`/codec.
- `src/main/resources/db/migration/V5__whatsapp_order_timeline.sql`; `application.yaml` con URL base de cuenta y catálogo.
- Conexión de pagos y estados legacy: retiro de `PaymentResultListener`, `PaymentResultService`, `PaymentEventMessage`, `PaymentEventMessageReader`, `OrderLifecycleMessage`, `OrderLifecycleMessageCodec` y métricas de pago.

## 9. Observabilidad y compatibilidad

- Métricas: `orders_created_total`, transiciones aplicadas/rechazadas por estado, ediciones aplicadas/rechazadas, comandos de stock emitidos, eventos de stock recibidos/ignorados/desconocidos; conservar las métricas del outbox y Actuator (RF-60).
- Logs con `orderId`, `orderNumber`, `actorRole`, estado origen/destino y resultado, sin cookies ni secretos.
- Se conserva el prefijo `/orders`, Actuator, health checks y variables de entorno existentes; se reemplaza el contrato anterior de `POST /orders/purchases` sin ruta legacy adicional (RF-8, RF-60).
- No se escribe fuera de la base `orders` (RF-61).
- No se envía WhatsApp ni se construye plantilla o enlace (RF-62).

## 10. Pruebas

- Unitarias de servicios: alta (stock nulo ilimitado, producto ajeno/inexistente, stock insuficiente, monedas mixtas agrupadas en `totalsByCurrency`, total HALF_UP, `orderNumber` `#xxxxxx`), timeline y permisos por rol/estado, transiciones felices y rechazos 401/403/404/409, edición con precios/monedas conservados en existentes y vigentes en nuevos, deltas de stock (altas, incrementos, reducciones, quitas), monedas mixtas permitidas, lista vacía, productos repetidos, concurrencia.
- Unitarias de `StockResultService` adaptado (no cambia estado ni timeline) y de codecs/mensajes (`OrderPlacedMessage` de `order.placed` con `orderNumber` y `totalsByCurrency` además de `eventId`, `eventType`, `occurredAt`, `orderId`, `tenantId` e `items`, con `total`/`currency` legacy poblados solo para pedidos de una sola moneda; comandos de stock).
- Pruebas web (`@WebMvcTest`) para todos los endpoints, contratos JSON, códigos 201/200/400/401/403/404/409 y paginación de 20 sin filtros.
- Pruebas de persistencia/migración con Testcontainers PostgreSQL: V5 aplica secuencia, columnas, timeline, checks de estados nuevos y normalización de legacy; Hibernate valida el esquema.
- Pruebas de outbox: atomicidad pedido+timeline+evento, publicación RabbitMQ/Kafka de `OrderPlacedMessage` con `orderNumber`, `totalsByCurrency` y los campos existentes (con `total`/`currency` legacy solo en pedidos de una sola moneda), sin pérdida con broker caído, reintentos y ningún `order.paid`/`order.cancelled`.
- `./mvnw verify` en verde con Checkstyle y cobertura.

## 11. Trazabilidad RF → plan

| RF | Sección |
|---|---|
| RF-1, RF-2, RF-3, RF-4, RF-5, RF-6 | §2, §5.4, §6.2, §6.3, §6.4 |
| RF-7, RF-8, RF-9, RF-10, RF-11, RF-12, RF-13, RF-14, RF-15, RF-16, RF-17, RF-18, RF-19, RF-20, RF-21 | §2, §3, §4, §5.1, §6.1, §6.5 |
| RF-22, RF-23, RF-24, RF-25 | §4, §5.3, §6.2 |
| RF-26, RF-27, RF-28, RF-29, RF-30, RF-31, RF-32 | §2, §3, §4, §5.1, §5.2, §5.3, §6.2 |
| RF-33, RF-34, RF-35 | §5.1, §5.4, §6.3 |
| RF-36, RF-37, RF-38 | §5.2, §5.4, §6.3 |
| RF-39, RF-40, RF-41, RF-42, RF-43, RF-44, RF-45, RF-46 | §3, §4, §5.2, §5.4, §6.4, §6.5 |
| RF-47, RF-48, RF-49 | §5.2, §5.4, §6.3 |
| RF-50, RF-51, RF-52, RF-53 | §3, §4, §6.3, §6.4, §7 |
| RF-54, RF-55, RF-56, RF-57, RF-58 | §3, §4, §6.5 |
| RF-59, RF-60, RF-61, RF-62, RF-63 | §2, §5.4, §6.5, §9 |
