package com.friendlyeshop.order.messaging.order.codec;

import com.friendlyeshop.order.messaging.order.model.dto.StockReleaseMessage;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
public class StockReleaseMessageCodec {

    private final JsonMapper jsonMapper;

    public StockReleaseMessageCodec(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    public String encode(StockReleaseMessage message) {
        return jsonMapper.writeValueAsString(message);
    }
}
