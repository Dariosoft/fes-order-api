package com.friendlyeshop.order.messaging.order.codec;

import com.friendlyeshop.order.messaging.order.model.dto.StockReserveMessage;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
public class StockReserveMessageCodec {

    private final JsonMapper jsonMapper;

    public StockReserveMessageCodec(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    public String encode(StockReserveMessage message) {
        return jsonMapper.writeValueAsString(message);
    }
}
