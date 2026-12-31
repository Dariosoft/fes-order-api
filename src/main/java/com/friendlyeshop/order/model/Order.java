package com.friendlyeshop.order.model;

import com.friendlyeshop.order.exception.OrderConflictException;
import com.friendlyeshop.order.model.dto.in.OrderCreationDetails;
import com.friendlyeshop.order.model.enums.ActorRole;
import com.friendlyeshop.order.model.enums.Currency;
import com.friendlyeshop.order.model.enums.OrderStatus;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.Getter;

@Entity
@Table(name = "orders")
@Getter
public class Order {

    @Id
    private UUID id;

    @Column(name = "order_number", nullable = false, unique = true)
    private long orderNumber;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "buyer_account_id", nullable = false)
    private UUID buyerAccountId;

    @Column(name = "buyer_name", length = 120)
    private String buyerName;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 40)
    private OrderStatus status;

    @Column(name = "total", precision = 19, scale = 2)
    private BigDecimal total;

    @Enumerated(EnumType.STRING)
    @Column(name = "currency", length = 3)
    private Currency currency;

    @Column(name = "delivery_street", length = 200)
    private String deliveryStreet;

    @Column(name = "delivery_number", length = 50)
    private String deliveryNumber;

    @Column(name = "delivery_locality", length = 120)
    private String deliveryLocality;

    @Column(name = "delivery_postal_code", length = 20)
    private String deliveryPostalCode;

    @Column(name = "delivery_province", length = 120)
    private String deliveryProvince;

    @Column(name = "delivery_notes", length = 500)
    private String deliveryNotes;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<OrderItem> items = new ArrayList<>();

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<OrderTimeline> timeline = new ArrayList<>();

    protected Order() {
    }

    public static Order create(OrderCreationDetails details) {
        Order order = new Order();
        order.id = UUID.randomUUID();
        order.orderNumber = details.orderNumber();
        order.tenantId = details.tenantId();
        order.buyerAccountId = details.buyerAccountId();
        order.buyerName = details.buyerName();
        order.status = OrderStatus.PLACED;
        order.total = details.total();
        order.currency = details.currency();
        order.deliveryStreet = details.deliveryAddress().street();
        order.deliveryNumber = details.deliveryAddress().number();
        order.deliveryLocality = details.deliveryAddress().locality();
        order.deliveryPostalCode = details.deliveryAddress().postalCode();
        order.deliveryProvince = details.deliveryAddress().province();
        order.deliveryNotes = details.deliveryNotes();
        order.createdAt = details.createdAt();
        order.addTimelineEntry(OrderStatus.PLACED, ActorRole.BUYER, details.createdAt());
        return order;
    }

    public void addItem(OrderItem item) {
        items.add(item);
    }

    public void replaceItems(List<OrderItem> newItems) {
        items.clear();
        items.addAll(newItems);
    }

    public void updateLegacyTotals(BigDecimal total, Currency currency) {
        this.total = total;
        this.currency = currency;
    }

    public void addTimelineEntry(OrderStatus eventType, ActorRole actorRole, Instant occurredAt) {
        if (hasMilestone(eventType)) {
            return;
        }
        timeline.add(OrderTimeline.create(this, eventType, actorRole, occurredAt));
    }

    public boolean hasMilestone(OrderStatus eventType) {
        return timeline.stream().anyMatch(entry -> entry.getEventType() == eventType);
    }

    public String formattedOrderNumber() {
        return formatNumber(orderNumber);
    }

    public static String formatNumber(long value) {
        return String.format("#%06d", value);
    }

    public void accept() {
        requireStatus(OrderStatus.PLACED);
        status = OrderStatus.PREPARING;
    }

    public void ship() {
        requireStatus(OrderStatus.PREPARING);
        status = OrderStatus.SHIPPED;
    }

    public void receive() {
        requireStatus(OrderStatus.SHIPPED);
        status = OrderStatus.RECEIVED;
    }

    public boolean isTerminal() {
        return status == OrderStatus.RECEIVED;
    }

    private void requireStatus(OrderStatus expected) {
        if (status != expected) {
            throw new OrderConflictException(
                    "La operación no está permitida para el estado " + status);
        }
    }
}
