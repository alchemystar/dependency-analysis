package com.example;

public class ThriftOrderEndpoint implements OrderThriftService.Iface {
    private ExternalOrderFacade orderFacade;

    @Override
    public String placeOrder(String id) {
        return orderFacade.handle(id);
    }

    public String ping(String id) {
        return id;
    }
}
