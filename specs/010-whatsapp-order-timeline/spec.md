# Spec 010 — Pedidos por WhatsApp con timeline, permisos y edición del vendedor

## Contexto y objetivo

Friendly E-Shop necesita que un comprador pueda iniciar un pedido desde el carrito y enviarlo por WhatsApp, y que `fes-order-api` sea la fuente de verdad de ese pedido, su precio acordado, sus estados y su timeline. Este corte agrega el alta de pedidos iniciados por WhatsApp, el detalle compartido entre comprador y vendedor con permisos según el rol, los listados de compras y ventas, y las acciones del vendedor para aceptar, editar ítems y enviar, así como la confirmación de recepción del comprador. Los estados del nuevo flujo (`PLACED`, `PREPARING`, `SHIPPED`, `RECEIVED`) reemplazan por completo al flujo legacy (`PENDING`, `STOCK_RESERVED`, `STOCK_REJECTED`, `PAID`, `CANCELLED`), se reutiliza la mensajería existente para `order.placed` y los comandos de stock, y los pagos quedan fuera de este corte.

## Usuarios / actores

- Comprador autenticado, dueño de sus pedidos y de su listado de compras.
- Vendedor autenticado, dueño del `tenantId` del shop y de su listado de ventas.
- `fes-account-api`, fuente de verdad de la sesión, direcciones, tienda y `shop_specs`.
- `fes-catalog-api`, fuente de verdad de productos, precios vigentes y stock.
- Consumidores de RabbitMQ y Kafka, que reciben eventos y comandos de stock.
- Equipo de operaciones, que depende de health checks, métricas y variables de entorno.

## Historias de usuario

- H1: Como comprador quiero crear un pedido desde el carrito con mi dirección y observaciones para enviarlo por WhatsApp al vendedor.
- H2: Como comprador quiero ver mis compras y el detalle de cada pedido con su timeline para seguir su estado.
- H3: Como vendedor quiero ver mis ventas y aceptar, editar cantidades o productos y enviar un pedido para gestionarlo.
- H4: Como comprador quiero confirmar que recibí el pedido para cerrar el timeline.
- H5: Como comprador o vendedor quiero que solo las cuentas autorizadas puedan ver o actuar sobre un pedido para proteger los datos del enlace compartido.
- H6: Como negocio quiero conservar el precio acordado al comprar y ajustar el stock por diferencias para no corromper inventario ni importes.
- H7: Como equipo de operaciones quiero mantener los endpoints, métricas y variables existentes para no romper el despliegue.

## Requisitos funcionales (criterios de aceptación en EARS)

### Sesión y autorización

- RF-1: EL SISTEMA validará toda solicitud de pedido contra la sesión vigente consultando `GET {ACCOUNT_API_BASE_URL}/accounts/session` y reenviando las cookies de la solicitud.
- RF-2: EL SISTEMA interpretará la sesión con la forma `{authenticated,id,email,name}`, donde `id` es el `accountId` del comprador y también el `tenantId`/`sellerAccountId` cuando la cuenta posee la tienda, sin agregar campos nuevos a la sesión.
- RF-3: SI la solicitud no presenta una sesión válida o la sesión no está autenticada, ENTONCES EL SISTEMA responderá 401 sin consultar ni modificar pedidos.
- RF-4: EL SISTEMA permitirá leer un pedido y ejecutar acciones sobre él solo al comprador dueño del pedido (`buyerAccountId` igual al `id` de la sesión) o al vendedor dueño del `tenantId` del pedido (`tenantId` igual al `id` de la sesión), según corresponda al rol y al estado.
- RF-5: EL SISTEMA no permitirá acceder al detalle de un pedido mediante un enlace compartido sin una sesión válida.
- RF-6: SI la cuenta autenticada no es comprador del pedido ni vendedor dueño de su `tenantId` según la operación solicitada, ENTONCES EL SISTEMA responderá 403 sin revelar datos del pedido ni modificarlo.

### Alta de pedido

- RF-7: CUANDO un comprador autenticado envíe `POST /orders/purchases` con `tenantId`, al menos un ítem con `productId` y `quantity`, `deliveryAddress` con calle, número, localidad, código postal y provincia, y `deliveryNotes` opcional, EL SISTEMA creará el pedido con el comprador tomado de la sesión y el vendedor `tenantId` indicado.
- RF-8: EL SISTEMA reemplazará el contrato anterior de `POST /orders/purchases` por el nuevo contrato sin mantener compatibilidad con el formato previo, conservando la ruta `/orders/purchases` bajo el prefijo `/orders` existente.
- RF-9: EL SISTEMA conservará en el pedido una instantánea de la dirección de entrega y las observaciones opcionales recibidas.
- RF-10: CUANDO cree un pedido, EL SISTEMA resolverá nombre, precio y moneda de cada producto y validará su stock consultando `GET {CATALOG_API_BASE_URL}/catalog/products/{productId}?ownerAccountId={tenantId}`.
- RF-11: SI un producto no tiene stock configurado en el catálogo, ENTONCES EL SISTEMA omitirá la validación de stock para ese producto.
- RF-12: SI un producto no existe, no pertenece al vendedor `tenantId` o no hay stock suficiente, ENTONCES EL SISTEMA responderá 400 y rechazará el alta sin crear el pedido ni sus eventos.
- RF-13: EL SISTEMA guardará en cada ítem el nombre, precio unitario acordado y moneda resueltos en el momento de la compra.
- RF-14: EL SISTEMA calculará los totales por moneda agrupando los ítems por su moneda: `totalsByCurrency` es una lista `[{currency, total}]` con la suma de `unitPrice * quantity` de cada moneda redondeada a 2 decimales con redondeo HALF_UP; un pedido puede contener ítems de distintas monedas sin dividirse ni bloquearse.
- RF-15: EL SISTEMA generará para cada pedido un `orderNumber` visible de 6 dígitos mediante una secuencia única global, único entre todos los pedidos y mostrado con el formato `#xxxxxx`.
- RF-16: EL SISTEMA asignará al pedido el estado inicial `PLACED` y registrará el hito `PLACED` (Pedido realizado) en su timeline con `actorRole` `BUYER`.
- RF-17: CUANDO el alta sea válida, EL SISTEMA responderá 201 con `orderId`, `orderNumber`, `status` `PLACED` y `totalsByCurrency`.
- RF-18: CUANDO registre un pedido, EL SISTEMA almacenará de forma atómica con el pedido su timeline y publicará el evento `order.placed` en RabbitMQ en el exchange `orders` con routing key `order.placed` hacia las colas `stock.reserve` y `seller.notify`, y en Kafka en el topic `orders.events`, sin perderlo si la mensajería no está disponible.
- RF-19: EL SISTEMA incluirá en el mensaje `OrderPlacedMessage` del evento `order.placed` (RabbitMQ `seller.notify`/`stock.reserve` y Kafka `orders.events`) los campos `orderNumber` visible de 6 dígitos y `totalsByCurrency` además de los campos existentes `eventId`, `eventType`, `occurredAt`, `orderId`, `tenantId` e `items`; los campos legacy `total` y `currency` solo se poblarán cuando el pedido tenga una única moneda y quedarán nulos u omitidos cuando el pedido sea multi-moneda, preservando el comportamiento existente de analítica para pedidos de una sola moneda.
- RF-20: SI el alta incumple una regla de validación local (ítems vacíos, cantidad no entera o no positiva, producto repetido o dirección incompleta), ENTONCES EL SISTEMA responderá 400 y rechazará la solicitud sin crear el pedido ni sus eventos.
- RF-21: EL SISTEMA permitirá crear un pedido a cualquier cuenta autenticada actuando como comprador, tomando siempre su `id` de sesión como `buyerAccountId`.

### Timeline y detalle

- RF-22: EL SISTEMA mantendrá el timeline del pedido con los hitos ordenados `PLACED` (Pedido realizado) → `PREPARING` (En preparación) → `SHIPPED` (Enviado) → `RECEIVED` (Recibido).
- RF-23: EL SISTEMA expondrá en el timeline solo los hitos alcanzados por el pedido, con la forma `{eventType, occurredAt, actorRole}`, donde `eventType` es el estado del hito y `actorRole` es `BUYER` o `SELLER` según quién lo provocó.
- RF-24: EL SISTEMA mostrará a comprador y vendedor siempre la línea de tiempo completa del pedido, cambiando únicamente las acciones y permisos disponibles para cada rol.
- RF-25: EL SISTEMA usará las etiquetas visibles en español `PLACED`/Pedido realizado, `PREPARING`/En preparación, `SHIPPED`/Enviado y `RECEIVED`/Recibido.
- RF-26: CUANDO el comprador autenticado consulte `GET /orders/purchases`, EL SISTEMA responderá 200 solo con sus pedidos en mini detalle con `orderId`, `orderNumber`, `createdAt`, `status`, `totalsByCurrency`, `itemCount` y nombre de tienda, ordenados por `createdAt` descendente, paginados de 20 elementos y sin filtros en este corte.
- RF-27: CUANDO el vendedor dueño consulte `GET /orders/sales`, EL SISTEMA responderá 200 solo con los pedidos de su `tenantId` en mini detalle con `orderId`, `orderNumber`, `createdAt`, `status`, `totalsByCurrency`, `itemCount` y nombre de comprador, ordenados por `createdAt` descendente, paginados de 20 elementos y sin filtros en este corte.
- RF-28: CUANDO el comprador o el vendedor dueño consulte `GET /orders/purchases/{orderId}`, EL SISTEMA responderá 200 con el detalle compartido `viewerRole` (`BUYER` o `SELLER`), `permissions`, `orderNumber`, `createdAt`, `status`, `items` con `{productId, name, quantity, unitPrice, currency}`, `totalsByCurrency`, `deliveryAddress`, `deliveryNotes` y `timeline`.
- RF-29: CUANDO el vendedor dueño consulte `GET /orders/sales/{orderId}`, EL SISTEMA responderá 200 con el mismo detalle de pedido, ítems, dirección, observaciones, timeline, `viewerRole` `SELLER` y `permissions` del vendedor.
- RF-30: EL SISTEMA devolverá `permissions` como lista de acciones permitidas entre `ACCEPT`, `EDIT`, `SHIP` y `RECEIVE`: el vendedor recibe `ACCEPT` en `PLACED` y `EDIT`/`SHIP` en `PREPARING`; el comprador recibe `RECEIVE` en `SHIPPED`; en estados sin acción disponible la lista es vacía.
- RF-31: EL SISTEMA calculará `viewerRole` según la sesión y el pedido; si una misma cuenta es comprador y vendedor, el contexto de compras la trata como `BUYER` y el contexto de ventas como `SELLER`.
- RF-32: SI alguien distinto del comprador dueño o del vendedor dueño solicita un listado o detalle que no le corresponde por rol, ENTONCES EL SISTEMA responderá 403 sin revelar datos.

### Compra: recepción

- RF-33: CUANDO el comprador dueño envíe `POST /orders/purchases/{orderId}/receive` sobre un pedido en `SHIPPED`, EL SISTEMA transicionará el pedido a `RECEIVED`, añadirá el hito `RECEIVED` con `actorRole` `BUYER` y responderá 200 con el detalle actualizado.
- RF-34: SI la recepción la solicita alguien distinto del comprador dueño, ENTONCES EL SISTEMA responderá 403 sin cambiar el estado.
- RF-35: SI la recepción se solicita sobre un pedido en estado distinto de `SHIPPED`, ENTONCES EL SISTEMA responderá 409 sin cambiar el estado ni añadir hitos.

### Venta: aceptación, edición y envío

- RF-36: CUANDO el vendedor dueño envíe `POST /orders/sales/{orderId}/accept` sobre un pedido en `PLACED`, EL SISTEMA transicionará el pedido a `PREPARING`, añadirá el hito `PREPARING` con `actorRole` `SELLER` y responderá 200 con el detalle actualizado.
- RF-37: SI la aceptación la solicita alguien distinto del vendedor dueño, ENTONCES EL SISTEMA responderá 403 sin cambiar el estado.
- RF-38: SI la aceptación se solicita sobre un pedido en estado distinto de `PLACED`, ENTONCES EL SISTEMA responderá 409 sin cambiar el estado ni añadir hitos.
- RF-39: CUANDO el vendedor dueño envíe `PUT /orders/sales/{orderId}/items` sobre un pedido en `PREPARING`, EL SISTEMA reemplazará los ítems del pedido por `items:[{productId, quantity}]`, validará productos, pertenencia y stock en `fes-catalog-api` y recalculará los totales por moneda (`totalsByCurrency`) del pedido.
- RF-40: EL SISTEMA exigirá en `PUT /orders/sales/{orderId}/items` una lista con al menos 1 ítem, `productId` únicos, todos los productos del vendedor dueño del pedido y cantidad entera mayor que 0; se permite mezclar monedas en los ítems.
- RF-41: EL SISTEMA no permitirá al vendedor cambiar el precio ni la moneda de ningún ítem; los ítems ya presentes conservan su `unitPrice` y `currency` acordados al cambiar cantidad y los ítems nuevos toman el precio y la moneda vigentes que devuelve `fes-catalog-api`.
- RF-42: EL SISTEMA ajustará el stock por edición por diferencia: aumentar la cantidad reserva la diferencia; reducir la cantidad libera la diferencia; quitar un ítem libera el ítem completo; agregar un ítem reserva el alta completa.
- RF-43: CUANDO aplique una edición válida, EL SISTEMA publicará los comandos de stock existentes en RabbitMQ: `stock.release` para las diferencias o ítems quitados y `stock.reserve` para las diferencias o ítems agregados, usando la topología existente.
- RF-44: SI la validación de productos, pertenencia, cantidades o stock falla durante la edición, ENTONCES EL SISTEMA responderá 400 y rechazará la edición sin modificar ítems ni totales y sin publicar comandos de stock.
- RF-45: SI la edición la solicita alguien distinto del vendedor dueño, ENTONCES EL SISTEMA responderá 403 sin modificar ítems, totales ni stock.
- RF-46: SI la edición se solicita sobre un pedido en estado distinto de `PREPARING`, ENTONCES EL SISTEMA responderá 409 sin modificar ítems, totales ni stock.
- RF-47: CUANDO el vendedor dueño envíe `POST /orders/sales/{orderId}/ship` sobre un pedido en `PREPARING`, EL SISTEMA transicionará el pedido a `SHIPPED`, añadirá el hito `SHIPPED` con `actorRole` `SELLER` y responderá 200 con el detalle actualizado.
- RF-48: SI el envío lo solicita alguien distinto del vendedor dueño, ENTONCES EL SISTEMA responderá 403 sin cambiar el estado.
- RF-49: SI el envío se solicita sobre un pedido en estado distinto de `PREPARING`, ENTONCES EL SISTEMA responderá 409 sin cambiar el estado ni añadir hitos.

### Restricciones de estado, concurrencia y eventos

- RF-50: MIENTRAS el pedido esté en `SHIPPED` o `RECEIVED`, EL SISTEMA no permitirá al vendedor aceptar, editar ni enviar el pedido.
- RF-51: MIENTRAS el pedido esté en `RECEIVED`, EL SISTEMA lo considerará terminal y no permitirá nuevas transiciones.
- RF-52: SI se solicita una transición o acción no permitida para el estado actual, ENTONCES EL SISTEMA responderá 409 sin modificar el pedido ni duplicar hitos.
- RF-53: SI dos solicitudes concurrentes intentan una transición o edición sobre el mismo pedido, ENTONCES EL SISTEMA aplicará solo una y responderá 409 a la otra sin duplicar hitos, eventos ni comandos de stock.
- RF-54: EL SISTEMA reemplazará los estados legacy `PENDING`, `STOCK_RESERVED`, `STOCK_REJECTED`, `PAID` y `CANCELLED` por los estados `PLACED`, `PREPARING`, `SHIPPED` y `RECEIVED`, adaptando la máquina de estados y los eventos de stock al timeline nuevo sin exponer ni aceptar los estados legacy.
- RF-55: CUANDO reciba los eventos existentes `stock.reserved` o `stock.rejected` desde la topología de stock, EL SISTEMA los confirmará de forma idempotente sin alterar el estado ni el timeline del pedido, registrando el hecho y la métrica correspondiente.
- RF-56: EL SISTEMA no procesará eventos de pago ni publicará `order.paid` ni `order.cancelled` en este corte, porque los pagos quedan fuera del nuevo flujo.
- RF-57: EL SISTEMA publicará solo `order.placed` como evento de dominio y los comandos de stock existentes; las transiciones a `PREPARING`, `SHIPPED` y `RECEIVED` se guardarán solo en el timeline interno del pedido sin emitir eventos de dominio nuevos.
- RF-58: SI se recibe un evento de stock para un pedido desconocido, ENTONCES EL SISTEMA confirmará la recepción, registrará el hecho y la métrica, y no actualizará ningún pedido.

### Integración, compatibilidad y límites

- RF-59: EL SISTEMA obtendrá las URL base de cuenta y catálogo desde `ACCOUNT_API_BASE_URL` y `CATALOG_API_BASE_URL`.
- RF-60: EL SISTEMA conservará el prefijo `/orders`, los health checks, las métricas y las variables de entorno existentes usados por Kubernetes.
- RF-61: EL SISTEMA no escribirá datos de catálogo, cuentas, direcciones ni pagos; solo pedidos, timeline y eventos de salida.
- RF-62: EL SISTEMA no contendrá lógica de pagos ni enviará mensajes de WhatsApp ni construirá la plantilla o el enlace en este corte.
- RF-63: EL SISTEMA responderá con códigos HTTP estándar: 401 sin sesión, 403 rol ajeno o cuenta no dueña, 404 pedido inexistente, 409 estado inválido o conflicto concurrente, 400 validación y 201/200 en éxitos.

## Requisitos no funcionales

- Seguridad: toda lectura o acción exige sesión válida y verificación de que la cuenta es compradora del pedido o dueña del shop (`tenantId`); el enlace compartido no es público.
- Autorización por rol y estado: cada endpoint admite solo al rol indicado y rechaza estados inválidos sin efectos secundarios.
- Integridad del precio: el pedido conserva el nombre, precio unitario acordado y moneda resueltos al comprar; el vendedor no puede cambiarlos y solo los ítems nuevos toman el precio y la moneda vigentes del catálogo. Un pedido puede mezclar monedas y sus totales se exponen siempre por moneda en `totalsByCurrency`.
- Ajuste de stock por diferencia: las ediciones emiten comandos solo por la diferencia necesaria, nunca por el ítem completo cuando solo cambia la cantidad.
- Atomicidad: el pedido, su timeline, sus ítems y sus eventos de salida no quedan separados entre sí.
- Mensajería: reutiliza RabbitMQ y Kafka existentes con entrega al menos una vez, admitiendo duplicados y sin pérdida si un broker no está disponible.
- Idempotencia de transiciones: acciones repetidas, inválidas o concurrentes no duplican hitos, eventos ni comandos de stock.
- Unicidad visible: `orderNumber` es único globalmente y se muestra como `#xxxxxx` de 6 dígitos.
- Trazabilidad: transiciones aplicadas, rechazadas, eventos de stock recibidos y publicaciones fallidas quedan registradas en logs y métricas.
- Idioma: los estados visibles usan las etiquetas `PLACED`/Pedido realizado, `PREPARING`/En preparación, `SHIPPED`/Enviado y `RECEIVED`/Recibido.
- Compatibilidad operativa: los endpoints, health checks, métricas y variables de entorno existentes siguen disponibles; el contrato viejo de `POST /orders/purchases` se reemplaza sin compatibilidad.
- Listados: mini detalle con orden por `createdAt` descendente, paginación fija de 20 elementos y sin filtros en este corte.
- Aislamiento de datos: `order-api` no administra direcciones ni `shop_specs` (pertenecen a `fes-account-api`) ni productos o stock como fuente de verdad (pertenecen a `fes-catalog-api`).
- Error HTTP: cada rechazo responde con el código estándar indicado (401, 403, 404, 409 o 400) y un error comprensible en español.

## Casos límite

- Solicitud sin sesión o con sesión vencida: 401 sin acceder al pedido aunque el enlace sea compartido.
- Sesión con `authenticated` falso o respuesta de sesión inválida: 401 sin consultar ni modificar pedidos.
- Comprador intentando acciones o listados de venta: 403 sin modificar el pedido.
- Vendedor de otro `tenantId` intentando leer o actuar sobre un pedido ajeno: 403 sin revelar datos.
- Comprador intentando leer o recibir un pedido ajeno: 403 sin revelar datos.
- Pedido inexistente en detalle o acción: 404.
- Pedido de otro dueño o inexistente en edición/aceptación/envío: 403 si es ajeno y 404 si no existe, sin efectos.
- Producto inexistente, de otro vendedor o sin stock suficiente en el alta: 400 sin crear pedido ni eventos.
- Producto sin stock configurado en el catálogo: se omite la validación de stock y el alta continúa.
- Ítems vacíos, cantidad no entera o no positiva, producto repetido o dirección incompleta: 400 sin crear pedido ni eventos.
- Pedido con ítems de distintas monedas: se crea sin dividirse ni bloquearse y los totales se agrupan por moneda en `totalsByCurrency`.
- Alta con cantidad no entera, cero o negativa: 400 sin crear pedido ni eventos.
- Mensajería caída al crear el pedido: el alta responde 201 y el evento queda pendiente para publicarse al volver.
- Reentrega o duplicado de `order.placed`: admisible por la garantía al menos una vez.
- Pedido con `orderNumber` generado: visible como `#xxxxxx`, único globalmente.
- Detalle del pedido por enlace compartido sin sesión: 401.
- Cuenta autenticada que es comprador y vendedor del mismo pedido: se comporta como `BUYER` en compras y `SELLER` en ventas.
- Recepción solicitada en estado distinto de `SHIPPED`: 409 sin cambiar el estado.
- Recepción solicitada por un vendedor o por otro comprador: 403 sin cambiar el estado.
- Aceptación solicitada en estado distinto de `PLACED`: 409 sin cambiar el estado.
- Edición solicitada fuera de `PREPARING`: 409 sin modificar ítems, totales ni stock.
- Edición solicitada por un comprador o vendedor ajeno: 403 sin modificar ítems, totales ni stock.
- Edición con lista vacía, productos repetidos, producto de otro vendedor o cantidad no entera/no positiva: 400 sin modificar ítems ni publicar comandos de stock.
- Edición que agrega un producto con moneda distinta: se acepta, el ítem conserva la moneda del catálogo y `totalsByCurrency` agrupa ambas monedas.
- Edición con producto inexistente o sin stock suficiente: 400 sin modificar ítems ni publicar comandos de stock.
- Edición de ítem existente con cambio de cantidad: conserva su `unitPrice` acordado y solo ajusta stock por la diferencia.
- Edición con producto con precio o moneda actualizados en catálogo durante la edición: los ítems ya presentes conservan su `unitPrice` y `currency`; los ítems nuevos toman el precio y la moneda vigentes.
- Edición que agrega un producto nuevo: reserva el alta completa y toma nombre, precio y moneda vigentes del catálogo.
- Edición que quita un producto: libera el ítem completo.
- Envío solicitado fuera de `PREPARING`: 409 sin cambiar el estado.
- Acción del vendedor después de `SHIPPED`: 409 o permisos vacíos según corresponda, sin modificar el pedido.
- Acción posterior a `RECEIVED`: 409 por ser estado terminal.
- Dos transiciones concurrentes sobre el mismo pedido: solo una se aplica y la otra recibe 409 sin duplicar hitos ni eventos.
- Dos ediciones concurrentes o una edición concurrente con una transición: solo una se aplica y la otra recibe 409 sin duplicar hitos ni comandos de stock.
- Evento `stock.reserved` o `stock.rejected` recibido o reentregado: se confirma sin alterar estado ni timeline.
- Evento de pago `payment.approved` o `payment.rejected` recibido: no se procesa en este corte.
- Listado sin pedidos: lista vacía paginada.
- Listado con más de 20 pedidos: se devuelven páginas de 20 elementos en orden descendente por `createdAt`.
- Listado con parámetros de filtro: no se aplican filtros en este corte.

## Fuera de alcance

- Administrar direcciones, tienda o `shop_specs`; viven en `fes-account-api`.
- Administrar productos, precios vigentes o stock como fuente de verdad; viven en `fes-catalog-api`.
- Enviar WhatsApp ni construir la plantilla o el link; pertenece a `fes-notifications-api`.
- Implementar UI (`fes-client-web`/`fes-panel-web`) ni proxies del panel (`fes-panel-api`).
- Tocar `fes-payment-api` o `fes-analytics-api`.
- Procesar pagos, reintentos de pago, eventos `payment.*`, estados `PAID`/`CANCELLED` o eventos `order.paid`/`order.cancelled`; los pagos no forman parte del nuevo flujo.
- Mantener compatibilidad con el contrato anterior de `POST /orders/purchases` ni con el flujo legacy de estados `PENDING`, `STOCK_RESERVED`, `STOCK_REJECTED`, `PAID` y `CANCELLED`.
- Declarar exchanges, colas, bindings, topics o topología de mensajería; pertenece a `infra`.
- Escribir tablas o datos de catálogo, pagos, cuentas o direcciones.
- Emitir eventos de dominio nuevos para `PREPARING`, `SHIPPED` o `RECEIVED`, o reabrir pedidos en `RECEIVED`.
- Recalcular retroactivamente precios ya acordados de ítems existentes.
- Filtros de búsqueda en los listados de compras y ventas.
- Hacer que los eventos de stock `stock.reserved`/`stock.rejected` cambien el estado o el timeline del pedido.

## Criterios de finalización

- Todos los RF tienen pruebas automatizadas en verde y `./mvnw verify` está en verde.
- Demo manual: un comprador autenticado crea un pedido mediante `POST /orders/purchases` y recibe 201 con `orderId`, `orderNumber` `#xxxxxx`, estado `PLACED` y `totalsByCurrency`; el timeline avanza `PLACED` → `PREPARING` → `SHIPPED` → `RECEIVED`.
- Demo manual: el vendedor ve sus ventas paginadas y acepta el pedido; edita ítems conservando precio y moneda de los existentes, tomando precio y moneda vigentes en los nuevos y emitiendo comandos de stock por diferencia; envía el pedido; el comprador confirma recepción.
- Demo manual: el comprador ve sus compras con nombre de tienda y el vendedor sus ventas con nombre de comprador, ordenados por fecha descendente y paginados de 20.
- Demo manual: cuentas no autorizadas reciben 401 sin sesión, 403 por rol ajeno o cuenta no dueña, 404 por pedido inexistente, 409 por estado inválido o conflicto concurrente y 400 por validación.
- El evento `order.placed` se publica en RabbitMQ (`orders`/`order.placed` hacia `stock.reserve` y `seller.notify`) y en Kafka (`orders.events`) sin pérdida si la mensajería está caída, e incluye `orderNumber` y `totalsByCurrency` junto con `eventId`, `eventType`, `occurredAt`, `orderId`, `tenantId` e `items`; los campos legacy `total` y `currency` se pueblan solo para pedidos de una sola moneda y quedan nulos u omitidos en pedidos multi-moneda.
- Los estados legacy no existen en el flujo nuevo y no se procesan pagos ni se publican `order.paid`/`order.cancelled`.
- Los endpoints existentes bajo `/orders`, los health checks, las métricas y las variables de entorno siguen respondiendo.
- No existe ninguna escritura en datos de catálogo, cuentas, direcciones ni pagos.

## Decisiones resueltas

- ~~¿Los estados nuevos PLACED, PREPARING, SHIPPED y RECEIVED sustituyen al flujo existente de PENDING, STOCK_RESERVED, STOCK_REJECTED, PAID y CANCELLED o conviven con él, y cómo se concilia la recepción de stock.reserved/stock.rejected y los pagos con el nuevo timeline?~~ Los estados nuevos reemplazan al flujo legacy; se adapta la máquina de estados y los eventos de stock al timeline nuevo; los pagos quedan fuera de este corte (RF-54, RF-55, RF-56).
- ~~¿El endpoint existente POST /purchases se conserva, se reemplaza por POST /orders/purchases o ambos deben seguir funcionando?~~ `POST /orders/purchases` se reemplaza por el contrato nuevo sin compatibilidad con el anterior, manteniendo la ruta `/orders/purchases` bajo el prefijo `/orders` existente (RF-8).
- ~~¿Qué campos devuelve GET {ACCOUNT_API_BASE_URL}/accounts/session para identificar al comprador y el tenantId del shop que posee el vendedor?~~ Devuelve `{authenticated,id,email,name}`; `id` es el `accountId` del comprador y también el `tenantId`/`sellerAccountId` cuando la cuenta posee la tienda; no se agregan campos nuevos (RF-2).
- ~~Al editar ítems existentes, ¿se conserva el precio unitario acordado en la compra o se actualiza con el precio vigente de catalog-api?~~ El vendedor no puede cambiar el precio ni la moneda de ningún ítem; el precio y la moneda vigentes viven siempre en `catalog-api`; los ítems ya presentes conservan su `unitPrice` y `currency` acordados al cambiar cantidad y los nuevos toman el precio y la moneda vigentes que devuelve `catalog-api` (RF-41).
- ~~Cuando el vendedor cambia la cantidad de un producto ya presente, ¿debe emitirse una reserva o liberación por la diferencia o por el ítem completo?~~ Delta por diferencia: aumentar reserva la diferencia; reducir libera la diferencia; quitar libera el ítem completo; agregar reserva el alta completa (RF-42, RF-43).
- ~~¿Deben publicarse eventos de dominio al pasar a PREPARING, SHIPPED y RECEIVED, y por qué canales, o solo se publican order.placed y los comandos de stock?~~ Solo se publica `order.placed` (Kafka `orders.events` y RabbitMQ `orders`/`seller.notify` con routing key `order.placed`) y los comandos de stock existentes; las transiciones a `PREPARING`/`SHIPPED`/`RECEIVED` se guardan solo en el timeline interno sin eventos de dominio nuevos (RF-57).
- ~~En la edición de ítems, ¿se permiten lista vacía, productos repetidos o moneda distinta a la del pedido, y qué validaciones exactas se aplican?~~ Lista con al menos 1 ítem, `productId` únicos, todos del vendedor dueño y cantidad entera mayor que 0; se elimina la restricción de moneda única y se permiten ítems de distintas monedas en el pedido (RF-40).
- ~~¿Qué acciones contiene el campo permissions y qué campos exactos tiene cada entrada del timeline?~~ `permissions` es lista de acciones permitidas `["ACCEPT","EDIT","SHIP","RECEIVE"]` según el caso; `timeline` es `[{eventType, occurredAt, actorRole}]`; ambos roles ven siempre la línea de tiempo completa y cambia la acción/permisos disponibles para cada uno (RF-23, RF-24, RF-30).
- ~~¿Qué formato, regla de generación y alcance de unicidad debe tener orderNumber?~~ Número visible de 6 dígitos generado por secuencia única global, mostrado como `#xxxxxx` (RF-15).
- ~~¿Qué campos componen el mini detalle y qué orden, filtros y paginación aplican a GET /orders/purchases y GET /orders/sales?~~ `orderId`, `orderNumber`, `createdAt`, `status`, `totalsByCurrency`, `itemCount` y nombre de tienda (compras) o nombre de comprador (ventas); orden `createdAt` descendente; paginación de 20 elementos; sin filtros en este corte (RF-26, RF-27).
- ~~¿Cómo se manejan los pedidos con ítems de distintas monedas en el alta, la edición y las respuestas?~~ Un pedido puede mezclar monedas sin dividirse ni bloquearse; los totales se calculan y exponen por moneda como `totalsByCurrency: [{currency, total}]` en el alta, listados mini detalle, detalle compartido y respuesta de edición; los ítems conservan su propia moneda y los existentes mantienen `unitPrice`/`currency` acordados mientras los nuevos toman precio/moneda de `catalog-api` (RF-14, RF-17, RF-26, RF-27, RF-28, RF-39, RF-40, RF-41).
- ~~¿Qué campos de total y moneda lleva `OrderPlacedMessage` para no romper la analítica existente?~~ Incluye `orderNumber` y `totalsByCurrency`; los campos legacy `total` y `currency` solo se pueblan cuando el pedido tiene una única moneda y quedan nulos u omitidos cuando es multi-moneda, preservando el comportamiento de analítica para pedidos de una sola moneda (RF-19).
- ~~¿Qué códigos HTTP debe devolver cada rechazo por sesión ausente, falta de permisos, estado inválido, validación y conflicto concurrente?~~ 401 sin sesión; 403 rol ajeno o cuenta no dueña; 404 pedido inexistente; 409 estado inválido o conflicto concurrente; 400 validación; 201/200 éxitos (RF-63).

## Dudas abiertas

Ninguna.
