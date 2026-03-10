package com.example;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class OrderController {
    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @GetMapping("/orders/{id}")
    public String place(String id) {
        return orderService.createOrder(id);
    }

    @GetMapping("/orders-local/{id}")
    public String local(String id) {
        return orderService.localOnly(id);
    }
}
