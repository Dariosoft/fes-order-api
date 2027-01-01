package com.friendlyeshop.order.service;

import com.friendlyeshop.order.model.enums.ActorRole;
import com.friendlyeshop.order.model.enums.OrderPermission;
import com.friendlyeshop.order.model.enums.OrderStatus;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class OrderPermissionService {

    public List<OrderPermission> permissions(ActorRole role, OrderStatus status) {
        if (role == ActorRole.BUYER) {
            return buyerPermissions(status);
        }
        return sellerPermissions(status);
    }

    private static List<OrderPermission> buyerPermissions(OrderStatus status) {
        if (status == OrderStatus.SHIPPED) {
            return List.of(OrderPermission.RECEIVE);
        }
        return List.of();
    }

    private static List<OrderPermission> sellerPermissions(OrderStatus status) {
        return switch (status) {
            case PLACED -> List.of(OrderPermission.ACCEPT);
            case PREPARING -> List.of(OrderPermission.EDIT, OrderPermission.SHIP);
            case SHIPPED, RECEIVED -> List.of();
        };
    }
}
