package com.example.payment.event;

public final class Topics {
    private Topics() {}
    public static final String PAYMENT_COMMANDS = "payment-commands"; // saga -> payment service (consumed here)
    public static final String PAYMENT_EVENTS   = "payment-events";   // payment service -> saga (produced here)
}
