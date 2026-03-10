package com.example;

public class OrderFacade {
    private OrderService orderService;

    public String handle(String id) {
        return orderService.createOrder(id);
    }
}
