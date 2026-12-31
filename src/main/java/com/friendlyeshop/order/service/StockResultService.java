package com.friendlyeshop.order.service;

import com.friendlyeshop.order.messaging.OrderEventMetrics;
import com.friendlyeshop.order.model.dto.in.StockResultDetails;
import com.friendlyeshop.order.model.enums.StockResultOutcome;
import com.friendlyeshop.order.repository.OrderRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StockResultService {

    private static final Logger LOG = LoggerFactory.getLogger(StockResultService.class);

    private final OrderRepository orderRepository;

    private final OrderEventMetrics metrics;

    public StockResultService(OrderRepository orderRepository, OrderEventMetrics metrics) {
        this.orderRepository = orderRepository;
        this.metrics = metrics;
    }

    @Transactional
    public StockResultOutcome apply(StockResultDetails result) {
        String resultTag = result.stockResultTag();
        if (!orderRepository.existsById(result.orderId())) {
            metrics.stockResultUnknown();
            LOG.warn(
                    "Received stock result eventType={} for unknown orderId={}",
                    result.eventType(), result.orderId());
            return StockResultOutcome.UNKNOWN;
        }
        metrics.stockResult(resultTag);
        LOG.info(
                "Confirmed stock result eventType={} orderId={} reason={} without changing timeline",
                result.eventType(), result.orderId(), result.reason());
        return StockResultOutcome.RECORDED;
    }
}
