# UML 010 — Pedidos por WhatsApp con timeline, permisos y edición del vendedor

El diseño corresponde a `order-api` con arquitectura Layered en `com.friendlyeshop.order`: `controller/`, `service/`, `repository/`, `model/` (entidades), `model/dto/` (`request/`, `in/`, `out/`), `model/enums/`, `client/`, `auth/`, `messaging/`, `config/` y `exception/`. `ApiPathConfig` mantiene el prefijo `/orders` para todos los controladores. La sesión se valida contra `ACCOUNT_API_BASE_URL` reenviando la cookie entrante; los productos se consultan en `CATALOG_API_BASE_URL`; la persistencia vive solo en la base `orders` con la migración `V5__whatsapp_order_timeline.sql`; la salida usa el outbox existente hacia RabbitMQ (exchange `orders`) y Kafka (`orders.events`). Un pedido puede mezclar monedas y sus totales se exponen siempre agrupados por moneda en `totalsByCurrency`.

## Flujo principal

```mermaid
sequenceDiagram
  autonumber
  actor Buyer as Comprador
  actor Seller as Vendedor
  participant PC as PurchaseOrderController
  participant SC as SalesOrderController
  participant Session as SessionResolver
  participant Account as AccountApiClient
  participant Catalog as CatalogApiClient
  participant Creation as OrderCreationService
  participant Query as OrderQueryService
  participant Trans as OrderTransitionService
  participant Edit as OrderEditService
  participant DB as PostgreSQL orders
  participant Relay as OutboxRelay (RABBIT/KAFKA)
  participant RMQ as RabbitMQ exchange orders
  participant Kafka as Kafka orders.events

  Buyer->>PC: POST /orders/purchases<br/>{tenantId, items[{productId,quantity}], deliveryAddress, deliveryNotes?}
  PC->>Session: resolve(cookie)
  Session->>Account: GET {ACCOUNT_API_BASE_URL}/accounts/session (Cookie)
  Account-->>Session: {authenticated,id,email,name}
  Session-->>PC: accountId=id, name
  PC->>Creation: create(details, session)
  Creation->>Catalog: GET {CATALOG_API_BASE_URL}/catalog/products/{productId}?ownerAccountId={tenantId}
  Catalog-->>Creation: {id,ownerAccountId,name,price,currency,stock,stage}
  Creation->>Creation: validar producto/stock (monedas mixtas permitidas),<br/>totalsByCurrency HALF_UP, orderNumber #%06d
  Creation->>DB: transacción: orders(PLACED, buyer_account_id, buyer_name, delivery snapshot)<br/>+ order_items + order_timeline(PLACED, BUYER)<br/>+ outbox_messages/outbox_deliveries(RABBIT, KAFKA)
  DB-->>Creation: pedido guardado
  Creation-->>PC: OrderResponse(orderId, orderNumber, PLACED, totalsByCurrency)
  PC-->>Buyer: 201 {orderId, orderNumber:"#xxxxxx", status:"PLACED", totalsByCurrency}

  Relay->>DB: lee deliveries PENDING
  Relay->>RMQ: order.placed (routing key order.placed, OrderPlacedMessage con orderNumber y totalsByCurrency)
  RMQ-->>RMQ: bindings existentes → colas stock.reserve y seller.notify
  Relay->>Kafka: order.placed key=orderId (OrderPlacedMessage con orderNumber y totalsByCurrency)

  Seller->>SC: GET /orders/sales?page=1
  SC->>Session: resolve(cookie)
  SC->>Query: listSales(session, page)
  Query->>DB: page 20 por tenant_id ORDER BY created_at DESC
  Query-->>SC: OrderPageResponse(items[...buyerName...], page, size=20, totalItems, totalPages)
  SC-->>Seller: 200

  Seller->>SC: POST /orders/sales/{orderId}/accept
  SC->>Trans: accept(orderId, session)
  Trans->>DB: transición condicional PLACED→PREPARING + timeline(PREPARING, SELLER)
  Trans-->>SC: OrderDetailResponse(viewerRole=SELLER, permissions=[EDIT,SHIP], timeline completo)
  SC-->>Seller: 200

  Seller->>SC: PUT /orders/sales/{orderId}/items<br/>{items:[{productId,quantity}]}
  SC->>Edit: editItems(orderId, items, session)
  Edit->>DB: pedido PREPARING + items actuales
  Edit->>Catalog: consulta productos del nuevo listado
  Catalog-->>Edit: nombre/precio vigente/stock/moneda
  Edit->>Edit: conserva unitPrice/currency de existentes; toma precio/moneda vigentes de nuevos<br/>calcula deltas stock.release/stock.reserve
  Edit->>DB: transacción: reemplaza items, recalcula totalsByCurrency, version++<br/>+ outbox stock.release y stock.reserve (RABBIT)
  Relay->>RMQ: stock.release / stock.reserve con {commandId, orderId, occurredAt, items}
  Edit-->>SC: OrderDetailResponse actualizado
  SC-->>Seller: 200

  Seller->>SC: POST /orders/sales/{orderId}/ship
  SC->>Trans: ship(orderId, session)
  Trans->>DB: PREPARING→SHIPPED + timeline(SHIPPED, SELLER) sin eventos de dominio
  SC-->>Seller: 200

  Buyer->>PC: GET /orders/purchases/{orderId}
  PC->>Session: resolve(cookie)
  PC->>Query: detail(orderId, session, BUYER context)
  Query-->>PC: OrderDetailResponse(viewerRole=BUYER, permissions=[RECEIVE], timeline completo)
  PC-->>Buyer: 200

  Buyer->>PC: POST /orders/purchases/{orderId}/receive
  PC->>Trans: receive(orderId, session)
  Trans->>DB: SHIPPED→RECEIVED + timeline(RECEIVED, BUYER) sin eventos de dominio
  Trans-->>PC: OrderDetailResponse actualizado
  PC-->>Buyer: 200

  Note over DB,RMQ: stock.reserved / stock.rejected en order.stock-results<br/>se confirman sin cambiar estado ni timeline.<br/>payments.events no se consume en este corte.
```

## Estructura

```mermaid
classDiagram
  namespace controller {
    class PurchaseOrderController {
      +create(CreateOrderRequest, cookie)
      +listPurchases(page, cookie)
      +purchaseDetail(orderId, cookie)
      +receive(orderId, cookie)
    }
    class SalesOrderController {
      +listSales(page, cookie)
      +saleDetail(orderId, cookie)
      +accept(orderId, cookie)
      +editItems(orderId, EditOrderItemsRequest, cookie)
      +ship(orderId, cookie)
    }
  }

  namespace auth {
    class SessionResolver {
      +resolve(cookieHeader) AuthenticatedSession
    }
  }

  namespace client {
    class AccountApiClient {
      +session(cookieHeader) SessionDetails
      +shopName(sellerAccountId) String
    }
    class CatalogApiClient {
      +product(productId, ownerAccountId) ProductDetails
    }
  }

  namespace service {
    class OrderCreationService {
      +create(CreateOrderDetails, session) OrderResponse
    }
    class OrderQueryService {
      +listPurchases(session, page) OrderPageResponse
      +listSales(session, page) OrderPageResponse
      +detail(orderId, session, context) OrderDetailResponse
    }
    class OrderTransitionService {
      +accept(orderId, session) OrderDetailResponse
      +ship(orderId, session) OrderDetailResponse
      +receive(orderId, session) OrderDetailResponse
    }
    class OrderEditService {
      +editItems(orderId, EditOrderItemsDetails, session) OrderDetailResponse
    }
    class OrderNumberService {
      +nextFormatted() String
    }
    class OrderPermissionService {
      +permissions(role, status) List~OrderPermission~
    }
    class StockResultService {
      +apply(StockResultDetails) StockResultOutcome
    }
  }

  namespace repository {
    class OrderRepository {
      +findPageByBuyer(buyerAccountId, pageable) Page~Order~
      +findPageByTenant(tenantId, pageable) Page~Order~
      +nextval_order_number_seq() long
    }
    class OrderTimelineRepository {
      +findByOrderId(orderId) List~OrderTimeline~
    }
  }

  namespace model {
    class Order {
      UUID id
      String orderNumber
      UUID buyerAccountId
      String buyerName
      UUID tenantId
      OrderStatus status
      String deliveryStreet
      String deliveryNumber
      String deliveryLocality
      String deliveryPostalCode
      String deliveryProvince
      String deliveryNotes
      Instant createdAt
      long version
      +accept()
      +ship()
      +receive()
    }
    class OrderItem {
      UUID productId
      String name
      int quantity
      BigDecimal unitPrice
      Currency currency
    }
    class OrderTimeline {
      UUID orderId
      OrderStatus eventType
      Instant occurredAt
      ActorRole actorRole
    }
  }

  namespace enums {
    class OrderStatus {
      <<enumeration>>
      PLACED
      PREPARING
      SHIPPED
      RECEIVED
    }
    class ActorRole {
      <<enumeration>>
      BUYER
      SELLER
    }
    class OrderPermission {
      <<enumeration>>
      ACCEPT
      EDIT
      SHIP
      RECEIVE
    }
  }

  namespace messaging {
    class OrderPlacedMessage {
      UUID eventId
      String eventType
      Instant occurredAt
      UUID orderId
      String orderNumber
      UUID tenantId
      List items
      List totalsByCurrency
      BigDecimal total
      Currency currency
    }
    class StockReserveMessage {
      UUID commandId
      UUID orderId
      Instant occurredAt
      List items
    }
    class StockReleaseMessage {
      UUID commandId
      UUID orderId
      Instant occurredAt
      List items
    }
    class OutboxMessage {
      UUID messageId
      String eventType
      UUID aggregateId
      String payload
      Instant occurredAt
    }
    class OutboxDelivery {
      UUID messageId
      OutboxBroker broker
      OutboxStatus status
      int attempts
      Instant nextAttemptAt
    }
    class StockResultListener {
      +onStockResult(Message, Channel)
    }
  }

  namespace dtoOut {
    class OrderResponse {
      orderId
      orderNumber
      status
      totalsByCurrency
    }
    class CurrencyTotalResponse {
      currency
      total
    }
    class OrderDetailResponse {
      viewerRole
      permissions
      orderNumber
      createdAt
      status
      items
      totalsByCurrency
      deliveryAddress
      deliveryNotes
      timeline
    }
    class OrderSummaryResponse {
      orderId
      orderNumber
      createdAt
      status
      totalsByCurrency
      itemCount
      storeName
      buyerName
    }
    class OrderPageResponse {
      items
      page
      size
      totalItems
      totalPages
    }
  }

  PurchaseOrderController --> OrderCreationService
  PurchaseOrderController --> OrderQueryService
  PurchaseOrderController --> OrderTransitionService
  SalesOrderController --> OrderQueryService
  SalesOrderController --> OrderTransitionService
  SalesOrderController --> OrderEditService

  OrderCreationService --> SessionResolver
  OrderQueryService --> SessionResolver
  OrderTransitionService --> SessionResolver
  OrderEditService --> SessionResolver

  SessionResolver --> AccountApiClient
  OrderQueryService --> AccountApiClient
  OrderCreationService --> CatalogApiClient
  OrderEditService --> CatalogApiClient

  OrderCreationService --> OrderRepository
  OrderCreationService --> OrderNumberService
  OrderCreationService ..> OrderPlacedMessage : encola en outbox
  OrderQueryService --> OrderRepository
  OrderTransitionService --> OrderRepository
  OrderEditService --> OrderRepository
  OrderEditService ..> StockReserveMessage : encola en outbox
  OrderEditService ..> StockReleaseMessage : encola en outbox

  OrderRepository --> Order
  Order *-- OrderItem
  Order *-- OrderTimeline
  Order --> OrderStatus
  OrderItem --> Currency
  OrderTimeline --> ActorRole

  OrderPermissionService ..> OrderPermission

  OutboxMessage *-- OutboxDelivery
  OrderPlacedMessage ..> OutboxMessage : payload
  StockReserveMessage ..> OutboxMessage : payload
  StockReleaseMessage ..> OutboxMessage : payload
  StockResultListener --> StockResultService

  OrderCreationService ..> OrderResponse
  OrderQueryService ..> OrderDetailResponse
  OrderQueryService ..> OrderPageResponse
  OrderPageResponse *-- OrderSummaryResponse
  OrderDetailResponse ..> OrderPermission
  OrderResponse *-- CurrencyTotalResponse
  OrderDetailResponse *-- CurrencyTotalResponse
  OrderSummaryResponse *-- CurrencyTotalResponse
```

## Reglas de contrato y estados

- **Estados**: `PLACED` (inicial) → `PREPARING` (acepta vendedor) → `SHIPPED` (envía vendedor) → `RECEIVED` (confirma comprador, terminal). Las transiciones `PREPARING`/`SHIPPED`/`RECEIVED` solo agregan `order_timeline`; no generan eventos de dominio.
- **Permisos**: `permissions` es `string[]` con `ACCEPT` (vendedor en `PLACED`), `EDIT`/`SHIP` (vendedor en `PREPARING`), `RECEIVE` (comprador en `SHIPPED`) o vacío; `timeline` es `[{eventType, occurredAt, actorRole}]` visible completo para ambos roles.
- **Códigos HTTP**: 401 sesión ausente/inválida; 403 rol ajeno o cuenta no dueña; 404 pedido inexistente; 409 estado inválido o conflicto concurrente; 400 validación; 201/200 éxitos.
- **Multi-moneda**: un pedido puede contener ítems de distintas monedas sin dividirse ni bloquearse; los totales se exponen por moneda en `totalsByCurrency: [{currency, total}]` (suma `unitPrice * quantity` agrupada por moneda, HALF_UP a 2 decimales) en la respuesta de alta, los listados mini detalle, el detalle compartido y la respuesta de edición. Cada ítem conserva su `currency` propia; en la edición los ítems existentes mantienen `unitPrice`/`currency` acordados y los nuevos toman precio/moneda de `catalog-api`.
- **Mensajería**: `order.placed` sale por exchange `orders` con routing key `order.placed` (bindings a `stock.reserve` y `seller.notify`) y por Kafka `orders.events` con key `orderId`; en ambos canales viaja `OrderPlacedMessage` con `orderNumber` y `totalsByCurrency` además de `eventId`, `eventType`, `occurredAt`, `orderId`, `tenantId` e `items`; los campos legacy `total`/`currency` solo se pueblan cuando el pedido tiene una única moneda y quedan nulos u omitidos si es multi-moneda. Las ediciones encolan `stock.release`/`stock.reserve` solo por RabbitMQ con diferencias de cantidad. `stock.results` se confirma sin alterar estado/timeline. No se consume `payments.events` ni se emiten `order.paid`/`order.cancelled`.
- **Persistencia**: solo base `orders`; migración `V5__whatsapp_order_timeline.sql`; secuencia global `order_number_seq`; `order_items.name`; `order_timeline` con PK `(order_id, event_type)`; `@Version` para concurrencia.
- **Compatibilidad**: se conserva el prefijo `/orders`, Actuator, health checks y variables de entorno; el contrato anterior de `POST /orders/purchases` se reemplaza sin compatibilidad y `ACCOUNT_API_BASE_URL`/`CATALOG_API_BASE_URL` son las nuevas variables de integración.
