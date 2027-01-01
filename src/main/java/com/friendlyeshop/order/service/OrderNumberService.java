package com.friendlyeshop.order.service;

import com.friendlyeshop.order.model.Order;
import com.friendlyeshop.order.repository.OrderRepository;
import org.springframework.stereotype.Service;

@Service
public class OrderNumberService {

    private final OrderRepository orderRepository;

    public OrderNumberService(OrderRepository orderRepository) {
        this.orderRepository = orderRepository;
    }

    public long next() {
        return orderRepository.nextOrderNumber();
    }

    public String format(long value) {
        return Order.formatNumber(value);
    }
}
