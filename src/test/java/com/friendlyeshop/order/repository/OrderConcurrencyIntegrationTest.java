package com.friendlyeshop.order.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.friendlyeshop.order.auth.session.AuthenticatedSession;
import com.friendlyeshop.order.client.catalog.CatalogApiClient;
import com.friendlyeshop.order.messaging.OrderEventMetrics;
import com.friendlyeshop.order.messaging.order.codec.StockReleaseMessageCodec;
import com.friendlyeshop.order.messaging.order.codec.StockReserveMessageCodec;
import com.friendlyeshop.order.messaging.outbox.repository.OutboxDeliveryRepository;
import com.friendlyeshop.order.messaging.outbox.repository.OutboxMessageRepository;
import com.friendlyeshop.order.model.Order;
import com.friendlyeshop.order.model.OrderItem;
import com.friendlyeshop.order.model.dto.in.DeliveryAddressDetails;
import com.friendlyeshop.order.model.dto.in.EditOrderItemsDetails;
import com.friendlyeshop.order.model.dto.in.OrderCreationDetails;
import com.friendlyeshop.order.model.dto.in.ProductDetails;
import com.friendlyeshop.order.model.dto.in.RequestedItemDetails;
import com.friendlyeshop.order.model.enums.ActorRole;
import com.friendlyeshop.order.model.enums.Currency;
import com.friendlyeshop.order.model.enums.OrderStatus;
import com.friendlyeshop.order.service.OrderEditService;
import com.friendlyeshop.order.service.OrderPermissionService;
import com.friendlyeshop.order.service.OrderStockDeltaCalculator;
import com.friendlyeshop.order.service.OrderTotalCalculator;
import com.friendlyeshop.order.service.OrderTransitionService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;

@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
@Testcontainers
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class OrderConcurrencyIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17");

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private OutboxMessageRepository outboxMessageRepository;

    @Autowired
    private OutboxDeliveryRepository outboxDeliveryRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private DataSource dataSource;

    @Test
    void concurrentAcceptAppliesOnlyOneTransition() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID buyerId = UUID.randomUUID();
        Order order = Order.create(new OrderCreationDetails(
                tenantId,
                buyerId,
                "Buyer",
                orderRepository.nextOrderNumber(),
                Instant.now(),
                new DeliveryAddressDetails("Calle", "123", "Centro", "1000", "BA"),
                null,
                List.of(),
                new BigDecimal("10.00"),
                Currency.ARS));
        orderRepository.saveAndFlush(order);
        OrderTransitionService service = transitionService();
        AuthenticatedSession seller = new AuthenticatedSession(tenantId, "seller@x.com", "Seller");

        List<Object> results = runConcurrently(
                () -> service.accept(order.getId(), seller),
                () -> service.accept(order.getId(), seller));

        assertThat(results).filteredOn(result -> "OK".equals(result)).hasSize(1);
        Object conflict = results.stream().filter(result -> !"OK".equals(result)).findFirst().orElseThrow();
        assertThat(conflict).isInstanceOfAny(
                com.friendlyeshop.order.exception.OrderConflictException.class,
                OptimisticLockingFailureException.class);
        assertThat(scalar("SELECT status FROM orders WHERE id = '" + order.getId() + "'"))
                .isEqualTo("PREPARING");
        assertThat(scalar("SELECT COUNT(*) FROM order_timeline WHERE order_id = '"
                + order.getId() + "' AND event_type = 'PREPARING'"))
                .isEqualTo("1");
    }

    @Test
    void concurrentEditsApplyOnlyOneEditAndEmitOneSetOfCommands() throws Exception {
        UUID tenantId = UUID.randomUUID();
        UUID buyerId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        Order order = Order.create(new OrderCreationDetails(
                tenantId,
                buyerId,
                "Buyer",
                orderRepository.nextOrderNumber(),
                Instant.now(),
                new DeliveryAddressDetails("Calle", "123", "Centro", "1000", "BA"),
                null,
                List.of(),
                new BigDecimal("20.00"),
                Currency.ARS));
        order.addItem(OrderItem.create(
                order, productId, "Remera", 2, new BigDecimal("10.00"), Currency.ARS));
        order.accept();
        order.addTimelineEntry(OrderStatus.PREPARING, ActorRole.SELLER, Instant.now());
        orderRepository.saveAndFlush(order);
        CatalogApiClient catalogApiClient = org.mockito.Mockito.mock(CatalogApiClient.class);
        org.mockito.Mockito.when(catalogApiClient.product(productId, tenantId))
                .thenReturn(Optional.of(new ProductDetails(
                        productId, tenantId, "Remera", new BigDecimal("10.00"),
                        Currency.ARS, 100, "ACTIVE")));
        OrderEditService service = editService(catalogApiClient);
        AuthenticatedSession seller = new AuthenticatedSession(tenantId, "seller@x.com", "Seller");

        List<Object> results = runConcurrently(
                () -> service.editItems(order.getId(),
                        new EditOrderItemsDetails(List.of(
                                new RequestedItemDetails(productId, 3))), seller),
                () -> service.editItems(order.getId(),
                        new EditOrderItemsDetails(List.of(
                                new RequestedItemDetails(productId, 4))), seller));

        assertThat(results).filteredOn(result -> "OK".equals(result)).hasSize(1);
        Object conflict = results.stream().filter(result -> !"OK".equals(result)).findFirst().orElseThrow();
        assertThat(conflict).isInstanceOfAny(
                com.friendlyeshop.order.exception.OrderConflictException.class,
                OptimisticLockingFailureException.class);
        long outboxMessages = outboxMessageRepository.count();
        assertThat(outboxMessages).isEqualTo(1);
        assertThat(outboxDeliveryRepository.count()).isEqualTo(1);
        long deliveries = scalarLong("SELECT COUNT(*) FROM outbox_deliveries WHERE broker = 'RABBIT'");
        assertThat(deliveries).isEqualTo(1);
    }

    private OrderTransitionService transitionService() {
        return new OrderTransitionService(
                orderRepository,
                new OrderPermissionService(),
                new OrderTotalCalculator(),
                new OrderEventMetrics(new SimpleMeterRegistry()));
    }

    private OrderEditService editService(CatalogApiClient catalogApiClient) {
        JsonMapper jsonMapper = JsonMapper.builder().build();
        return new OrderEditService(
                orderRepository,
                catalogApiClient,
                new OrderTotalCalculator(),
                new OrderPermissionService(),
                new OrderStockDeltaCalculator(),
                outboxMessageRepository,
                outboxDeliveryRepository,
                new StockReleaseMessageCodec(jsonMapper),
                new StockReserveMessageCodec(jsonMapper),
                new OrderEventMetrics(new SimpleMeterRegistry()));
    }

    private List<Object> runConcurrently(Callable<Object> first, Callable<Object> second)
            throws Exception {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<Object> one = executor.submit(task(first, template, ready, start));
            Future<Object> two = executor.submit(task(second, template, ready, start));
            ready.await();
            start.countDown();
            return List.of(one.get(), two.get());
        } finally {
            executor.shutdownNow();
        }
    }

    private Callable<Object> task(
            Callable<Object> action,
            TransactionTemplate template,
            CountDownLatch ready,
            CountDownLatch start) {
        return () -> {
            ready.countDown();
            start.await();
            try {
                template.executeWithoutResult(status -> {
                    try {
                        action.call();
                    } catch (RuntimeException exception) {
                        throw exception;
                    } catch (Exception exception) {
                        throw new IllegalStateException(exception);
                    }
                });
                return "OK";
            } catch (Exception exception) {
                return exception;
            }
        };
    }

    private String scalar(String sql) throws Exception {
        try (Connection connection = dataSource.getConnection();
                Statement statement = connection.createStatement();
                var result = statement.executeQuery(sql)) {
            result.next();
            return result.getString(1);
        }
    }

    private long scalarLong(String sql) throws Exception {
        try (Connection connection = dataSource.getConnection();
                Statement statement = connection.createStatement();
                var result = statement.executeQuery(sql)) {
            result.next();
            return result.getLong(1);
        }
    }
}
