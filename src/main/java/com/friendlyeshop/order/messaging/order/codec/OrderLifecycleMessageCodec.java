package com.friendlyeshop.order.messaging.order.codec;

import com.friendlyeshop.order.messaging.order.model.dto.OrderLifecycleMessage;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
public class OrderLifecycleMessageCodec {

    private final JsonMapper jsonMapper;

    public OrderLifecycleMessageCodec(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    public String encode(OrderLifecycleMessage message) {
        return jsonMapper.writeValueAsString(message);
    }
}
