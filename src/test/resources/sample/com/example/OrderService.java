package com.example;

import org.springframework.stereotype.Service;

@Service
public class OrderService {
    private final PaymentClient paymentClient;

    public OrderService(PaymentClient paymentClient) {
        this.paymentClient = paymentClient;
    }

    public String createOrder(String id) {
        return submit(id);
    }

    String submit(String id) {
        return paymentClient.charge(id);
    }

    public String localOnly(String id) {
        return id + "-local";
    }
}
