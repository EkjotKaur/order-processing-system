package com.ekjot.orderprocessing.enums;

public enum ShipmentStatus {
    CREATED,
    PACKED,
    SHIPPED,
    DELIVERED,
    RETURNED,
    CANCELLED;

    public boolean canTransitionTo(ShipmentStatus next){
        return switch (this){
            case CREATED -> next == PACKED || next == CANCELLED;
            case PACKED -> next == SHIPPED || next == CANCELLED;
            case SHIPPED -> next == DELIVERED || next == RETURNED;
            case DELIVERED, RETURNED, CANCELLED -> false;
        };
    }
}
